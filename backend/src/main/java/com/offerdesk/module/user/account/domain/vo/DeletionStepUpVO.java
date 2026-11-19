package com.offerdesk.module.user.account.domain.vo;

/** 注销二次认证的短时令牌，5 分钟内有效且只能用于 DELETE /me。 */
public record DeletionStepUpVO(String token, long expiresIn) {
}
