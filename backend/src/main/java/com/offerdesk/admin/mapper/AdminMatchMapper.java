package com.offerdesk.admin.mapper;

import com.offerdesk.admin.entity.AuditLogEntity;
import com.offerdesk.admin.entity.MatchReportRowEntity;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/**
 * 管理端匹配报告查询与复核。
 *
 * <p>列表只取分数、覆盖、门槛、证据条数等元数据；items / gaps / input_snapshot
 * 属于用户原始内容，管理端不返回。
 * 复核历史从 audit_logs 还原（action=MATCH_REVIEW），审计是唯一事实来源。
 */
@Mapper
public interface AdminMatchMapper {

    String COLUMNS = "r.id, r.user_id, u.nickname AS user_name, r.job_id, j.title AS job_title, "
            + "r.score, r.coverage_ratio, r.gate_score, JSON_LENGTH(r.items) AS evidence_count, "
            + "r.engine, r.review_status, a.email AS reviewed_by, r.reviewed_at, r.review_note, "
            + "r.created_at ";

    String FROM = "FROM match_reports r "
            + "LEFT JOIN jobs j ON j.id = r.job_id "
            + "LEFT JOIN users u ON u.id = r.user_id "
            + "LEFT JOIN admin_users a ON a.id = r.reviewed_by_admin_id ";

    String FILTERS = "WHERE 1 = 1 "
            + "<if test='q != null and q != \"\"'>"
            + "AND (j.title LIKE CONCAT('%', #{q}, '%') OR j.company LIKE CONCAT('%', #{q}, '%') "
            + "OR u.nickname LIKE CONCAT('%', #{q}, '%')) "
            + "</if>"
            + "<if test='username != null and username != \"\"'>"
            + "AND u.nickname LIKE CONCAT('%', #{username}, '%') </if>"
            + "<if test='reviewStatus != null and reviewStatus != \"\"'>AND r.review_status = #{reviewStatus} </if>"
            + "<if test='minScore != null'>AND r.score &gt;= #{minScore} </if>";

    /** 匹配报告列表：created_at 倒序游标分页；调用方传 limit+1 判断下一页。 */
    @Select("<script>SELECT " + COLUMNS + FROM + FILTERS
            + "<if test='cursorCreatedAt != null'>"
            + "AND (r.created_at &lt; #{cursorCreatedAt} OR (r.created_at = #{cursorCreatedAt} "
            + "AND r.id &lt; #{cursorId})) "
            + "</if>"
            + "ORDER BY r.created_at DESC, r.id DESC LIMIT #{limit} OFFSET #{offset}"
            + "</script>")
    List<MatchReportRowEntity> list(@Param("q") String q,
            @Param("username") String username,
            @Param("reviewStatus") String reviewStatus,
            @Param("minScore") Integer minScore,
            @Param("cursorCreatedAt") LocalDateTime cursorCreatedAt,
            @Param("cursorId") Long cursorId,
            @Param("limit") int limit,
            @Param("offset") int offset);

    @Select("<script>SELECT COUNT(*) " + FROM + FILTERS + "</script>")
    long count(@Param("q") String q,
            @Param("username") String username,
            @Param("reviewStatus") String reviewStatus,
            @Param("minScore") Integer minScore);

    @Select("SELECT " + COLUMNS + FROM + "WHERE r.id = #{id}")
    MatchReportRowEntity findById(@Param("id") long id);

    /**
     * 复核落库：状态、复核人、时间与备注一次写完。
     * 带「当前状态」条件做乐观校验：两个管理员同时复核同一份报告时，
     * 后提交的一方返回 0 而不是静默覆盖前者的结论。
     */
    @Update("UPDATE match_reports SET review_status = #{reviewStatus}, "
            + "reviewed_by_admin_id = #{adminId}, reviewed_at = #{reviewedAt}, review_note = #{note} "
            + "WHERE id = #{id} AND review_status = #{expectedStatus}")
    int updateReview(@Param("id") long id, @Param("reviewStatus") String reviewStatus,
            @Param("expectedStatus") String expectedStatus,
            @Param("adminId") long adminId, @Param("reviewedAt") LocalDateTime reviewedAt,
            @Param("note") String note);

    /** 复核历史：从审计日志还原，附操作者邮箱。 */
    @Select("SELECT a.id, a.user_id, a.admin_id, a.admin_role, a.actor_type, a.action, a.resource_type, "
            + "a.resource_id, a.request_id, a.ip, a.result, a.meta, a.created_at, au.email AS actor_email "
            + "FROM audit_logs a LEFT JOIN admin_users au ON au.id = a.admin_id "
            + "WHERE a.action = 'MATCH_REVIEW' AND a.resource_type = 'MATCH_REPORT' "
            + "AND a.resource_id = #{reportId} ORDER BY a.id DESC LIMIT #{limit}")
    List<AuditLogEntity> reviewHistory(@Param("reportId") long reportId, @Param("limit") int limit);
}