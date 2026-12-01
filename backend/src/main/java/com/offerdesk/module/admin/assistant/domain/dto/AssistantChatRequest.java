package com.offerdesk.module.admin.assistant.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 管理端 AI 助手单轮问答请求。
 *
 * <p>context_type 只支持 OVERVIEW / PARSE / MATCH；PARSE 与 MATCH 必须带 context_id。
 * question 在服务层还会再脱敏一次，长度上限与前端保持一致。</p>
 */
public record AssistantChatRequest(
        @NotBlank(message = "question 必填")
        @Size(max = 2000, message = "question 最多 2000 字") String question,
        @NotBlank(message = "context_type 必填") String contextType,
        Long contextId) {
}
