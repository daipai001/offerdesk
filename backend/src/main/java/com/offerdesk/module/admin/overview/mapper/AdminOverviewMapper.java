package com.offerdesk.module.admin.overview.mapper;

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

    /**
     * P95 耗时：在「有耗时样本」的日志里取降序第 floor(5%) + 1 个。
     *
     * <p>只统计 latency_ms 非空的行：解析失败的日志往往没有耗时，
     * 若用总日志数算 offset，样本数会被虚增，P95 的位置偏后，甚至取不到值。
     */
    @Select("SELECT latency_ms FROM ("
            + "SELECT latency_ms, ROW_NUMBER() OVER (ORDER BY latency_ms DESC) AS rn, "
            + "COUNT(*) OVER () AS cnt FROM analyzer_logs WHERE target_type = 'JOB' "
            + "AND latency_ms IS NOT NULL "
            + "AND created_at >= #{fromTime} AND created_at < #{toTime}) t "
            + "WHERE t.rn = FLOOR(t.cnt * 0.05) + 1")
    Integer findP95Latency(@Param("fromTime") LocalDateTime fromTime,
            @Param("toTime") LocalDateTime toTime);

    @Select("SELECT COALESCE(SUM(cost_cny), 0) FROM analyzer_logs "
            + "WHERE created_at >= #{fromTime} AND created_at < #{toTime}")
    BigDecimal sumModelCost(@Param("fromTime") LocalDateTime fromTime, @Param("toTime") LocalDateTime toTime);

    @Select("SELECT COUNT(*) FROM exports WHERE created_at >= #{fromTime} AND created_at < #{toTime}")
    long countExports(@Param("fromTime") LocalDateTime fromTime, @Param("toTime") LocalDateTime toTime);

    @Select("SELECT COUNT(*) FROM exports WHERE status IN ('FAILED', 'EXPIRED') "
            + "AND created_at >= #{fromTime} AND created_at < #{toTime}")
    long countExportFailures(@Param("fromTime") LocalDateTime fromTime, @Param("toTime") LocalDateTime toTime);

    /** 冷静期已结束但还未批准/清理的删除工单。 */
    @Select("SELECT COUNT(*) FROM deletion_requests WHERE status = 'COOLING' AND purge_at <= #{now}")
    long countDeletionDue(@Param("now") LocalDateTime now);

    @Select("SELECT COUNT(*) FROM audit_logs WHERE action = 'ADMIN_LOGIN' AND result = 'FAILED' "
            + "AND created_at >= #{fromTime} AND created_at < #{toTime}")
    long countAdminLoginFailures(@Param("fromTime") LocalDateTime fromTime,
            @Param("toTime") LocalDateTime toTime);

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

    /** 失败解析按错误类型分布（按次数排序，前端负责滚动展示）。 */
    @Select("SELECT COALESCE(error_type, 'UNKNOWN') AS label, COUNT(*) AS total FROM analyzer_logs "
            + "WHERE target_type = 'JOB' AND success = 0 "
            + "AND created_at >= #{fromTime} AND created_at < #{toTime} "
            + "GROUP BY label ORDER BY total DESC LIMIT 50")
    List<Map<String, Object>> errorDistribution(@Param("fromTime") LocalDateTime fromTime,
            @Param("toTime") LocalDateTime toTime);
}