package com.offerdesk.admin.vo;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Map;

/**
 * 系统设置出参（契约 AdminSettings）。
 *
 * <p>嵌套对象按契约用 camelCase 字段（flags.externalParse 等），
 * 全局 SNAKE_CASE 只作用于外层与顶层 updated_at。
 * 缺字段时用默认值补全，保证前端拿到的结构稳定。
 */
public record AdminSettingsVO(
        FeatureFlags flags,
        ModelConfig model,
        RetentionPolicy retention,
        OffsetDateTime updatedAt) {

    @JsonNaming(PropertyNamingStrategies.LowerCamelCaseStrategy.class)
    public record FeatureFlags(
            boolean externalParse,
            boolean wechatPush,
            boolean autoRetry,
            boolean purgeJob,
            boolean manualReview) {

        public static FeatureFlags from(Map<String, Object> source) {
            return new FeatureFlags(
                    bool(source, "externalParse", true),
                    bool(source, "wechatPush", true),
                    bool(source, "autoRetry", true),
                    bool(source, "purgeJob", true),
                    bool(source, "manualReview", true));
        }
    }

    @JsonNaming(PropertyNamingStrategies.LowerCamelCaseStrategy.class)
    public record ModelConfig(
            String provider,
            String region,
            BigDecimal dailyBudgetCny,
            int timeoutSeconds,
            String fallback) {

        public static ModelConfig from(Map<String, Object> source) {
            Object budget = source == null ? null : source.get("dailyBudgetCny");
            return new ModelConfig(
                    text(source, "provider", ""),
                    text(source, "region", ""),
                    budget instanceof Number number ? BigDecimal.valueOf(number.doubleValue())
                            : BigDecimal.ZERO,
                    (int) number(source, "timeoutSeconds", 120),
                    text(source, "fallback", "RULE"));
        }
    }

    @JsonNaming(PropertyNamingStrategies.LowerCamelCaseStrategy.class)
    public record RetentionPolicy(
            int auditDays,
            int analyzerDays,
            int backupDays) {

        public static RetentionPolicy from(Map<String, Object> source) {
            return new RetentionPolicy(
                    (int) number(source, "auditDays", 730),
                    (int) number(source, "analyzerDays", 30),
                    (int) number(source, "backupDays", 30));
        }
    }

    // ------------------------------------------------------------------

    private static boolean bool(Map<String, Object> source, String key, boolean defaultValue) {
        Object value = source == null ? null : source.get(key);
        return value instanceof Boolean flag ? flag : defaultValue;
    }

    private static long number(Map<String, Object> source, String key, long defaultValue) {
        Object value = source == null ? null : source.get(key);
        return value instanceof Number number ? number.longValue() : defaultValue;
    }

    private static String text(Map<String, Object> source, String key, String defaultValue) {
        Object value = source == null ? null : source.get(key);
        return value instanceof String text && !text.isBlank() ? text : defaultValue;
    }
}