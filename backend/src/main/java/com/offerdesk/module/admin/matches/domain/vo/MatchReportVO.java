package com.offerdesk.module.admin.matches.domain.vo;

import com.offerdesk.module.admin.matches.domain.entity.MatchReportRowEntity;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import com.offerdesk.common.util.AdminTime;

/**
 * 匹配报告出参（契约 MatchReport）。
 *
 * <p>只有分数、覆盖、门槛、证据条数与复核元数据；不返回 items/gaps/input_snapshot
 * 等用户原始内容。coverage 取 coverage_ratio（0..1）。
 */
public record MatchReportVO(
        String id,
        String userId,
        String userName,
        String jobTitle,
        int score,
        BigDecimal coverage,
        BigDecimal gateScore,
        int evidenceCount,
        String engine,
        String reviewStatus,
        String reviewedBy,
        OffsetDateTime reviewedAt,
        OffsetDateTime createdAt) {

    public static MatchReportVO of(MatchReportRowEntity row) {
        return new MatchReportVO(
                Long.toString(row.id),
                row.userId == null ? null : Long.toString(row.userId),
                row.userName,
                row.jobTitle == null ? "岗位已删除" : row.jobTitle,
                row.score == null ? 0 : row.score,
                row.coverageRatio == null ? BigDecimal.ZERO : row.coverageRatio,
                row.gateScore == null ? BigDecimal.ZERO : row.gateScore,
                row.evidenceCount == null ? 0 : row.evidenceCount,
                row.engine,
                row.reviewStatus,
                row.reviewedBy,
                AdminTime.toOffset(row.reviewedAt),
                AdminTime.toOffset(row.createdAt));
    }
}