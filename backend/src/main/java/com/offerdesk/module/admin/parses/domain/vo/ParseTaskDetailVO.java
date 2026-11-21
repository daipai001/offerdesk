package com.offerdesk.module.admin.parses.domain.vo;

import com.offerdesk.module.admin.parses.domain.entity.ParseLogRowEntity;
import java.math.BigDecimal;
import java.time.OffsetDateTime;

/**
 * 解析任务详情（契约 ParseTaskDetail = ParseTask + 附加字段）。
 *
 * <p>redacted_excerpt 是岗位原文的脱敏摘要：折叠空白后最多 120 字，
 * 只用于让运营判断「解析的是哪段内容」，不返回 JD 全文。
 */
public record ParseTaskDetailVO(
        String id,
        String userId,
        String userName,
        String jobTitle,
        String engine,
        String status,
        BigDecimal confidence,
        int latencyMs,
        int tokens,
        BigDecimal costCny,
        String errorType,
        int retryCount,
        OffsetDateTime createdAt,
        String parseTaskId,
        String redactedExcerpt,
        String requestId) {

    private static final int EXCERPT_LIMIT = 120;

    public static ParseTaskDetailVO of(ParseLogRowEntity row) {
        return of(row, excerpt(row.jdExcerpt));
    }

    public static ParseTaskDetailVO of(ParseLogRowEntity row, String redactedExcerpt) {
        ParseTaskVO summary = ParseTaskVO.of(row);
        return new ParseTaskDetailVO(
                summary.id(),
                summary.userId(),
                summary.userName(),
                summary.jobTitle(),
                summary.engine(),
                summary.status(),
                summary.confidence(),
                summary.latencyMs(),
                summary.tokens(),
                summary.costCny(),
                summary.errorType(),
                summary.retryCount(),
                summary.createdAt(),
                row.parseTaskId,
                redactedExcerpt == null ? "" : redactedExcerpt,
                row.requestId);
    }

    /** 折叠换行与连续空白，超长截断并加省略号。 */
    public static String excerpt(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String collapsed = raw.replaceAll("\\s+", " ").trim();
        return collapsed.length() <= EXCERPT_LIMIT
                ? collapsed
                : collapsed.substring(0, EXCERPT_LIMIT) + "…";
    }
}