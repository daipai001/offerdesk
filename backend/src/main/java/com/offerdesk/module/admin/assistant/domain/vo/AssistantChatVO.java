package com.offerdesk.module.admin.assistant.domain.vo;

import java.math.BigDecimal;

/**
 * 单轮问答结果。answer 是纯文本，前端只能按文本渲染，不能当 HTML 注入。
 */
public record AssistantChatVO(
        String answer,
        String contextType,
        Long contextId,
        String model,
        int tokensIn,
        int tokensOut,
        BigDecimal costCny,
        long latencyMs) {
}
