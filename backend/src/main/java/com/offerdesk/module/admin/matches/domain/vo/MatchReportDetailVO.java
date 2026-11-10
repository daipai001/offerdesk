package com.offerdesk.module.admin.matches.domain.vo;

import com.offerdesk.module.admin.matches.domain.entity.MatchReportRowEntity;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * 匹配报告详情（契约 MatchReportDetail = MatchReport + review_note + review_history）。
 */
public record MatchReportDetailVO(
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
        OffsetDateTime createdAt,
        String reviewNote,
        List<MatchReviewEventVO> reviewHistory) {

    public static MatchReportDetailVO of(MatchReportRowEntity row, List<MatchReviewEventVO> history) {
        MatchReportVO summary = MatchReportVO.of(row);
        return new MatchReportDetailVO(
                summary.id(),
                summary.userId(),
                summary.userName(),
                summary.jobTitle(),
                summary.score(),
                summary.coverage(),
                summary.gateScore(),
                summary.evidenceCount(),
                summary.engine(),
                summary.reviewStatus(),
                summary.reviewedBy(),
                summary.reviewedAt(),
                summary.createdAt(),
                row.reviewNote,
                history);
    }
}