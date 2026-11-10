package com.offerdesk.module.user.auth.domain.dto;

import jakarta.validation.constraints.NotBlank;

/** 登录前资料预览请求：只用于回显已存在用户的昵称/头像，不创建账号、不签发令牌。 */
public record WechatPreviewRequest(
        @NotBlank(message = "code 不能为空") String code) {
}
