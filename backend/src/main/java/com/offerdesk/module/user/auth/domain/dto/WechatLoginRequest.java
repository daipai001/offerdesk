package com.offerdesk.module.user.auth.domain.dto;

import jakarta.validation.constraints.NotBlank;
/**
 * 微信登录请求，包含 code 与协议版本。
 */
public record WechatLoginRequest(
        @NotBlank(message = "code 不能为空") String code,
        @NotBlank(message = "agreement_version 不能为空") String agreementVersion) {
}
