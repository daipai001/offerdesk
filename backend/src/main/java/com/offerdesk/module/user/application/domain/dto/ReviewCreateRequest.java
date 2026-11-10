package com.offerdesk.module.user.application.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 写复盘请求。原文保留，summary 留给后续结构化摘要。
 */
public record ReviewCreateRequest(
        @NotBlank(message = "round 不能为空")
        @Pattern(regexp = "TECH1|TECH2|HR|OTHER", message = "round 非法")
        String round,

        @NotBlank(message = "raw_text 不能为空")
        @Size(max = 10000, message = "raw_text 最多 10000 字")
        String rawText) {
}
