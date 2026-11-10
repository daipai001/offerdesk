package com.offerdesk.module.admin.audit.mapper;

import com.offerdesk.module.admin.audit.domain.entity.AuditLogEntity;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 管理端审计日志查询（只读）。
 *
 * <p>与 AdminAuditMapper 分工：那个只负责写入，这个只负责检索与导出。
 * 查询 LEFT JOIN admin_users 补操作者邮箱（管理员后来被删时邮箱为 null，
 * actor 退回 ADMIN:{id}，审计记录本身不受影响）。
 */
@Mapper
public interface AdminAuditQueryMapper {

    String COLUMNS = "a.id, a.user_id, a.admin_id, a.admin_role, a.actor_type, a.action, "
            + "a.resource_type, a.resource_id, a.request_id, a.ip, a.result, a.meta, a.created_at, "
            + "au.email AS actor_email ";

    String FROM = "FROM audit_logs a LEFT JOIN admin_users au ON au.id = a.admin_id ";

    String FILTERS = "WHERE 1 = 1 "
            + "<if test='q != null and q != \"\"'>"
            + "AND (a.action LIKE CONCAT('%', #{q}, '%') OR a.resource_type LIKE CONCAT('%', #{q}, '%') "
            + "OR a.request_id LIKE CONCAT('%', #{q}, '%') OR a.ip LIKE CONCAT('%', #{q}, '%')) "
            + "</if>"
            + "<if test='action != null and action != \"\"'>AND a.action = #{action} </if>"
            + "<if test='result != null and result != \"\"'>AND a.result = #{result} </if>"
            + "<if test='fromTime != null'>AND a.created_at &gt;= #{fromTime} </if>"
            + "<if test='toTime != null'>AND a.created_at &lt; #{toTime} </if>";

    /** 审计列表：created_at 倒序游标分页；调用方传 limit+1 判断是否有下一页。 */
    @Select("<script>SELECT " + COLUMNS + FROM + FILTERS
            + "<if test='cursorCreatedAt != null'>"
            + "AND (a.created_at &lt; #{cursorCreatedAt} OR (a.created_at = #{cursorCreatedAt} "
            + "AND a.id &lt; #{cursorId})) "
            + "</if>"
            + "ORDER BY a.created_at DESC, a.id DESC LIMIT #{limit} OFFSET #{offset}"
            + "</script>")
    List<AuditLogEntity> list(@Param("q") String q,
            @Param("action") String action,
            @Param("result") String result,
            @Param("fromTime") LocalDateTime fromTime,
            @Param("toTime") LocalDateTime toTime,
            @Param("cursorCreatedAt") LocalDateTime cursorCreatedAt,
            @Param("cursorId") Long cursorId,
            @Param("limit") int limit,
            @Param("offset") int offset);

    @Select("<script>SELECT COUNT(*) " + FROM + FILTERS + "</script>")
    long count(@Param("q") String q,
            @Param("action") String action,
            @Param("result") String result,
            @Param("fromTime") LocalDateTime fromTime,
            @Param("toTime") LocalDateTime toTime);

    /** 导出用：相同筛选，一次取一批；行数上限由调用方控制。 */
    @Select("<script>SELECT " + COLUMNS + FROM + FILTERS
            + "ORDER BY a.created_at DESC, a.id DESC LIMIT #{limit}</script>")
    List<AuditLogEntity> listForExport(@Param("q") String q,
            @Param("action") String action,
            @Param("result") String result,
            @Param("fromTime") LocalDateTime fromTime,
            @Param("toTime") LocalDateTime toTime,
            @Param("limit") int limit);

    @Select("SELECT " + COLUMNS + FROM + "WHERE a.id = #{id}")
    AuditLogEntity findById(@Param("id") long id);
}