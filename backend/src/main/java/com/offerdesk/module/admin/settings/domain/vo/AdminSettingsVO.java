package com.offerdesk.module.admin.settings.domain.vo;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Map;

/**
 * 系统设置出参（契约 AdminSettings）。
 *
 * <p>嵌套对象按契约用 camelCase 字段（flags.externalParse 等）。
 * 全局 SNAKE_CASE 只作用于外层与顶层 updated_at。
 * 缺字段时用默认值补全，保证前端拿到的结构稳定。</p>
 *
 * <p>model 里的三个值都是运行时真正生效的值；runtime 是部署环境的只读快照，
 * 模型名、接口地址与密钥不会写回数据库。</p>
 */
public record AdminSettingsVO(
        FeatureFlags flags,
        ModelConfig model,
        RuntimeInfo runtime,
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

    /** 页面可编辑的模型参数；模型名 / 地址留空表示使用部署环境默认值。 */
    @JsonNaming(PropertyNamingStrategies.LowerCamelCaseStrategy.class)
    public record ModelConfig(
            boolean enabled,
            String modelName,
            String baseUrl,
            BigDecimal dailyBudgetCny,
            int timeoutSeconds,
            String fallback) {
    }

    /** 当前生效的 AI 运行快照，只读展示；密钥只暴露是否已配置和来源。 */
    @JsonNaming(PropertyNamingStrategies.LowerCamelCaseStrategy.class)
    public record RuntimeInfo(
            boolean aiEnabled,
            boolean aiAvailable,
            String model,
            String baseUrl,
            boolean apiKeyConfigured,
            String apiKeySource) {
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
}
