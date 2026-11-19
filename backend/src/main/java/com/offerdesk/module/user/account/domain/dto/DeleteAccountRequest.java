package com.offerdesk.module.user.account.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 注销请求。confirmText 必须精确为“确认注销”，避免误触。
 */
public record DeleteAccountRequest(
        @NotBlank(message = "confirm_text 不能为空")
        String confirmText,

        @NotBlank(message = "step_up_token 不能为空")
        String stepUpToken,

        @Size(max = 255, message = "reason 最多 255 字")
        String reason) {
}
