package com.offerdesk.module.admin.overview.domain.vo;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * 运营总览出参（契约 Overview）。
 *
 * <p>KPIs：
 * <ul>
 *   <li>active_users：区间内 updated_at 有变化的用户数（库中没有专门的活跃时间列，用更新时间近似）；</li>
 *   <li>new_users：区间内新注册用户数；</li>
 *   <li>parse_success_rate：解析尝试的成功率（0..1）；</li>
 *   <li>p95_latency_seconds：解析耗时 P95（秒）；</li>
 *   <li>model_cost_cny：解析成本合计；</li>
 *   <li>pending_requests：待处理的数据工单（导出进行中 + 删除冷静期）。</li>
 * </ul>
 */
public record OverviewVO(
        Kpis kpis,
        List<Alert> alerts,
        List<TrendPoint> parseTrend,
        List<ErrorBucket> errorDistribution,
        OffsetDateTime generatedAt) {

    public record Kpis(
            long activeUsers,
            long newUsers,
            BigDecimal parseSuccessRate,
            BigDecimal p95LatencySeconds,
            BigDecimal modelCostCny,
            long pendingRequests) {
    }

    /** level 只允许 info / warn / bad；target 是前端跳转的模块路径。 */
    public record Alert(String level, String title, String detail, String target) {
    }

    public record TrendPoint(String date, long count, BigDecimal successRate) {
    }

    public record ErrorBucket(String label, long count) {
    }
}