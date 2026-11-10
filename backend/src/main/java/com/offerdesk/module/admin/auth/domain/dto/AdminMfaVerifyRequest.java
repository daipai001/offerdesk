package com.offerdesk.module.admin.auth.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * MFA 第二步校验：凭登录第一步返回的 mfa_ticket + 6 位动态码换正式令牌。
 * 票据 5 分钟过期，失败会计入登录失败次数。
 */
public record AdminMfaVerifyRequest(
        @NotBlank(message = "mfa_ticket 不能为空")
        @Size(max = 1024, message = "mfa_ticket 过长") String mfaTicket,
        @NotBlank(message = "code 不能为空")
        @Pattern(regexp = "\\d{6}", message = "code 必须是 6 位数字") String code) {
}
