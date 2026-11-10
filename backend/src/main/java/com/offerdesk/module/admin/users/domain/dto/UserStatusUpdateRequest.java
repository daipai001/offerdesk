package com.offerdesk.module.admin.users.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 禁用/启用用户请求。
 * status 只允许 ACTIVE / DISABLED；reason 仅禁用时有意义（会写进 disabled_reason 与审计）。
 */
public record UserStatusUpdateRequest(
        @NotBlank(message = "status 必填") String status,
        @Size(max = 128, message = "reason 最长 128 字") String reason) {
}