package com.offerdesk.module.admin.auth.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/** 只提交一个 6 位动态码：绑定 MFA 时校验暂存密钥用。 */
public record AdminMfaCodeRequest(
        @NotBlank(message = "code 不能为空")
        @Pattern(regexp = "\\d{6}", message = "code 必须是 6 位数字") String code) {
}
