package com.offerdesk.module.admin.settings.domain.dto;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import java.math.BigDecimal;

/**
 * 系统设置局部更新（契约 AdminSettingsPatch）。
 *
 * <p>只提交需要改的节与字段；字段为 null 表示「本次不动」。
 * 嵌套对象用 camelCase 字段，与读取接口保持同一命名。
 */
public record AdminSettingsPatch(
        Flags flags,
        Model model,
        Retention retention) {

    @JsonNaming(PropertyNamingStrategies.LowerCamelCaseStrategy.class)
    public record Flags(
            Boolean externalParse,
            Boolean wechatPush,
            Boolean autoRetry,
            Boolean purgeJob,
            Boolean manualReview) {
    }

    @JsonNaming(PropertyNamingStrategies.LowerCamelCaseStrategy.class)
    public record Model(
            Boolean enabled,
            String modelName,
            String baseUrl,
            String apiKey,
            Boolean clearApiKey,
            BigDecimal dailyBudgetCny,
            Integer timeoutSeconds,
            String fallback) {
    }

    @JsonNaming(PropertyNamingStrategies.LowerCamelCaseStrategy.class)
    public record Retention(
            Integer auditDays,
            Integer analyzerDays,
            Integer backupDays) {
    }
}