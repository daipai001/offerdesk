package com.offerdesk.admin.mapper;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 运营总览的跨表聚合查询（只读）。
 *
 * <p>区间统一为 [fromTime, toTime) 的左闭右开区间，时间列都是 UTC。
 * 解析相关指标来自 analyzer_logs；工单积压来自 exports / deletion_requests。
 */
@Mapper
public interface AdminOverviewMapper {

    /** 区间内有过更新（近似「活跃」）的用户数。 */
    @Select("SELECT COUNT(*) FROM users WHERE deleted_at IS NULL "
            + "AND updated_at >= #{fromTime} AND updated_at < #{toTime}")
    long countActiveUsers(@Param("fromTime") LocalDateTime fromTime, @Param("toTime") LocalDateTime toTime);

    @Select("SELECT COUNT(*) FROM users WHERE deleted_at IS NULL "
            + "AND created_at >= #{fromTime} AND created_at < #{toTime}")
    long countNewUsers(@Param("fromTime") LocalDateTime fromTime, @Param("toTime") LocalDateTime toTime);

    @Select("SELECT COUNT(*) FROM analyzer_logs WHERE target_type = 'JOB' "
            + "AND created_at >= #{fromTime} AND created_at < #{toTime}")
    long countParses(@Param("fromTime") LocalDateTime fromTime, @Param("toTime") LocalDateTime toTime);

    @Select("SELECT COALESCE(SUM(success), 0) FROM analyzer_logs WHERE target_type = 'JOB' "
            + "AND created_at >= #{fromTime} AND created_at < #{toTime}")
    long countParseSuccess(@Param("fromTime") LocalDateTime fromTime, @Param("toTime") LocalDateTime toTime);

    /** 取降序第 offset 个耗时：offset = floor(0.05 * 样本数) 即 P95。 */
    @Select("SELECT latency_ms FROM analyzer_logs WHERE target_type = 'JOB' "
            + "AND created_at >= #{fromTime} AND created_at < #{toTime} "
            + "ORDER BY latency_ms DESC LIMIT 1 OFFSET #{offset}")
    Integer findLatencyAtDescOffset(@Param("fromTime") LocalDateTime fromTime,
            @Param("toTime") LocalDateTime toTime, @Param("offset") int offset);

    @Select("SELECT COALESCE(SUM(cost_cny), 0) FROM analyzer_logs "
            + "WHERE created_at >= #{fromTime} AND created_at < #{toTime}")
    BigDecimal sumModelCost(@Param("fromTime") LocalDateTime fromTime, @Param("toTime") LocalDateTime toTime);

    /** 待处理工单：导出进行中 + 删除冷静期/待清理（不看区间，取当前积压）。 */
    @Select("SELECT (SELECT COUNT(*) FROM exports WHERE status IN ('PENDING', 'RUNNING')) "
            + "+ (SELECT COUNT(*) FROM deletion_requests WHERE status IN ('COOLING', 'PURGE_QUEUED'))")
    long countPendingRequests();

    /** 按天聚合解析次数与成功次数。 */
    @Select("SELECT DATE_FORMAT(created_at, '%Y-%m-%d') AS day, COUNT(*) AS total, "
            + "COALESCE(SUM(success), 0) AS ok FROM analyzer_logs WHERE target_type = 'JOB' "
            + "AND created_at >= #{fromTime} AND created_at < #{toTime} "
            + "GROUP BY day ORDER BY day")
    List<Map<String, Object>> parseTrend(@Param("fromTime") LocalDateTime fromTime,
            @Param("toTime") LocalDateTime toTime);

    /** 失败解析按错误类型分布（前 5）。 */
    @Select("SELECT COALESCE(error_type, 'UNKNOWN') AS label, COUNT(*) AS total FROM analyzer_logs "
            + "WHERE target_type = 'JOB' AND success = 0 "
            + "AND created_at >= #{fromTime} AND created_at < #{toTime} "
            + "GROUP BY label ORDER BY total DESC LIMIT 5")
    List<Map<String, Object>> errorDistribution(@Param("fromTime") LocalDateTime fromTime,
            @Param("toTime") LocalDateTime toTime);
}