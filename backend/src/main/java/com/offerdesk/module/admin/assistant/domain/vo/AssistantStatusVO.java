package com.offerdesk.module.admin.assistant.domain.vo;

import java.math.BigDecimal;

/**
 * 助手可用性与预算状态。只返回布尔值和模型名，不回显接口地址、密钥或任何原始内容。
 *
 * <p>remainingCny 为 null 表示没有设置每日预算上限。</p>
 */
public record AssistantStatusVO(
        boolean enabled,
        boolean available,
        boolean apiKeyConfigured,
        String model,
        BigDecimal budgetCny,
        BigDecimal spentTodayCny,
        BigDecimal remainingCny,
        int rateLimitPerMinute,
        int maxQuestionChars) {
}
