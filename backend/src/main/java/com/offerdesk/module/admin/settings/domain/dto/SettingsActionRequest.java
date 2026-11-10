package com.offerdesk.module.admin.settings.domain.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 危险操作请求（契约 /admin/settings/actions）。
 * confirm_text 必须等于「确认执行」，用于防止误点。
 */
public record SettingsActionRequest(
        @NotBlank(message = "action 必填") String action,
        String confirmText) {
}