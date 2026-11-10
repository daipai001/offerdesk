package com.offerdesk.module.user.application.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.OffsetDateTime;

/**
 * 创建面试计划请求。round 只允许 TECH1 / TECH2 / HR。
 */
public record InterviewCreateRequest(
        @NotBlank(message = "round 不能为空")
        @Pattern(regexp = "TECH1|TECH2|HR", message = "round 非法")
        String round,

        @NotNull(message = "scheduled_at 不能为空")
        OffsetDateTime scheduledAt,

        @Size(max = 512, message = "note 最多 512 字") String note,

        Integer seq) {
}
