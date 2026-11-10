package com.offerdesk.module.admin.parses.domain.vo;

import com.offerdesk.module.admin.parses.domain.entity.ParseLogRowEntity;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Locale;
import com.offerdesk.common.util.AdminTime;

/**
 * 解析任务出参（契约 ParseTask）。
 *
 * <p>id 是 analyzer_logs 的 id（一次解析尝试）；confidence 取岗位当前的 avg_confidence；
 * tokens 为 tokens_in + tokens_out，cost_cny 由外部模型调用记录（未接入计费时为空）。
 * 解析在本系统是同步的，所以 status 只会是 DONE / FAILED / TIMEOUT。
 */
public record ParseTaskVO(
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
        OffsetDateTime createdAt) {

    public static ParseTaskVO of(ParseLogRowEntity row) {
        return new ParseTaskVO(
                Long.toString(row.id),
                row.userId == null ? null : Long.toString(row.userId),
                row.userName,
                row.jobTitle == null ? "未命名岗位" : row.jobTitle,
                engineOf(row),
                statusOf(row),
                row.avgConfidence == null ? BigDecimal.ZERO : row.avgConfidence,
                row.latencyMs == null ? 0 : row.latencyMs,
                (row.tokensIn == null ? 0 : row.tokensIn) + (row.tokensOut == null ? 0 : row.tokensOut),
                row.costCny,
                row.errorType,
                row.retryCount == null ? 0 : row.retryCount,
                AdminTime.toOffset(row.createdAt));
    }

    public static String statusOf(ParseLogRowEntity row) {
        if (Boolean.TRUE.equals(row.success)) {
            return "DONE";
        }
        String error = row.errorType == null ? "" : row.errorType.toUpperCase(Locale.ROOT);
        return error.contains("TIMEOUT") ? "TIMEOUT" : "FAILED";
    }

    /** mode 只允许 LLM / RULE；历史行的 AUTO 一律按规则引擎展示。 */
    public static String engineOf(ParseLogRowEntity row) {
        return "LLM".equals(row.engine) ? "LLM" : "RULE";
    }
}