package com.offerdesk.admin.mapper;

import com.offerdesk.admin.entity.ParseLogRowEntity;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 管理端解析任务查询。
 *
 * <p>数据源是 analyzer_logs（每次解析尝试一行），JOIN 岗位与用户补充标题、昵称、置信度。
 * 解析在本系统是同步的，所以不存在 RUNNING 状态的日志；按 RUNNING 筛选会返回空集，
 * 这是数据事实，不用假的「进行中」行去凑。
 */
@Mapper
public interface AdminParseMapper {

    String COLUMNS = "a.id, a.user_id, u.nickname AS user_name, a.target_id AS job_id, "
            + "j.title AS job_title, j.company, a.mode AS engine, a.success, a.latency_ms, "
            + "a.tokens_in, a.tokens_out, a.cost_cny, a.error_type, a.retry_count, a.parse_task_id, "
            + "a.request_id, j.avg_confidence, a.created_at ";

    String FROM = "FROM analyzer_logs a "
            + "LEFT JOIN jobs j ON j.id = a.target_id "
            + "LEFT JOIN users u ON u.id = a.user_id ";

    String FILTERS = "WHERE a.target_type = 'JOB' "
            + "<if test='q != null and q != \"\"'>"
            + "AND (j.title LIKE CONCAT('%', #{q}, '%') OR j.company LIKE CONCAT('%', #{q}, '%') "
            + "OR u.nickname LIKE CONCAT('%', #{q}, '%') OR a.parse_task_id LIKE CONCAT('%', #{q}, '%')) "
            + "</if>"
            + "<if test='username != null and username != \"\"'>"
            + "AND u.nickname LIKE CONCAT('%', #{username}, '%') </if>"
            + "<if test='engine != null and engine != \"\"'>AND a.mode = #{engine} </if>"
            + "<if test='status == \"DONE\"'>AND a.success = 1 </if>"
            + "<if test='status == \"FAILED\"'>AND a.success = 0 "
            + "AND (a.error_type IS NULL OR a.error_type NOT LIKE '%TIMEOUT%') </if>"
            + "<if test='status == \"TIMEOUT\"'>AND a.success = 0 AND a.error_type LIKE '%TIMEOUT%' </if>"
            + "<if test='status == \"RUNNING\"'>AND 1 = 0 </if>";

    /** 解析任务列表：created_at 倒序游标分页；调用方传 limit+1 判断下一页。 */
    @Select("<script>SELECT " + COLUMNS + FROM + FILTERS
            + "<if test='cursorCreatedAt != null'>"
            + "AND (a.created_at &lt; #{cursorCreatedAt} OR (a.created_at = #{cursorCreatedAt} "
            + "AND a.id &lt; #{cursorId})) "
            + "</if>"
            + "ORDER BY a.created_at DESC, a.id DESC LIMIT #{limit} OFFSET #{offset}"
            + "</script>")
    List<ParseLogRowEntity> list(@Param("q") String q,
            @Param("username") String username,
            @Param("status") String status,
            @Param("engine") String engine,
            @Param("cursorCreatedAt") LocalDateTime cursorCreatedAt,
            @Param("cursorId") Long cursorId,
            @Param("limit") int limit,
            @Param("offset") int offset);

    @Select("<script>SELECT COUNT(*) " + FROM + FILTERS + "</script>")
    long count(@Param("q") String q,
            @Param("username") String username,
            @Param("status") String status,
            @Param("engine") String engine);

    /** 详情：在列表列之外带上一段岗位原文（最多 160 字，出参前再按脱敏摘要截断）。 */
    @Select("SELECT " + COLUMNS + ", LEFT(j.jd_raw, 160) AS jd_excerpt " + FROM
            + "WHERE a.target_type = 'JOB' AND a.id = #{id}")
    ParseLogRowEntity findById(@Param("id") long id);

    /** 同一岗位最新一条解析日志；重试/切规则模式后用它返回新的任务。 */
    @Select("SELECT id FROM analyzer_logs WHERE target_type = 'JOB' "
            + "AND target_id = #{jobId} AND user_id = #{userId} ORDER BY id DESC LIMIT 1")
    Long findLatestId(@Param("userId") long userId, @Param("jobId") long jobId);

    /** 岗位仍在（未删除）才允许重新解析。 */
    @Select("SELECT id FROM jobs WHERE id = #{jobId} AND user_id = #{userId} AND deleted_at IS NULL")
    Long findJobId(@Param("userId") long userId, @Param("jobId") long jobId);
}