package com.offerdesk.module.user.application.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** 编辑已写复盘：只允许改正轮次和原文，不改变来源投递。 */
public record ReviewUpdateRequest(
        @NotBlank(message = "round 不能为空")
        @Pattern(regexp = "TECH1|TECH2|HR|OTHER", message = "round 非法") String round,
        @NotBlank(message = "raw_text 不能为空")
        @Size(max = 10000, message = "raw_text 最多 10000 字符") String rawText) {
}
