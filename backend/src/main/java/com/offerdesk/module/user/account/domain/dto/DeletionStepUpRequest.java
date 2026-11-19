package com.offerdesk.module.user.account.domain.dto;

import jakarta.validation.constraints.NotBlank;

/** 注销前二次认证：用一次新的微信 code 证明是本人。 */
public record DeletionStepUpRequest(
        @NotBlank(message = "code 不能为空")
        String code) {
}
