package com.offerdesk.module.user.notification.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 微信订阅授权上报。额度由服务端维护，客户端不传。
 */
public record NotificationConsentRequest(
        @NotBlank(message = "template_id 不能为空")
        @Size(max = 64, message = "template_id 过长") String templateId,

        @NotBlank(message = "status 不能为空")
        @Pattern(regexp = "GRANTED|DENIED", message = "status 只能是 GRANTED 或 DENIED") String status) {
}
