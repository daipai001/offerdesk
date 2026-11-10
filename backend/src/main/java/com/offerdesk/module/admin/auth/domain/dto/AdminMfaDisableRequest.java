package com.offerdesk.module.admin.auth.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 关闭 MFA：要求再验一次口令，避免别人拿到当前会话就能把第二因素关掉。 */
public record AdminMfaDisableRequest(
        @NotBlank(message = "password 不能为空")
        @Size(max = 72, message = "password 过长") String password) {
}
