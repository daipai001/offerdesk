package com.offerdesk.module.user.auth.domain.vo;

/**
 * 刷新令牌响应。旧 refresh_token 在签发新令牌时立即失效（轮换机制）。
 */
public record RefreshResponse(String accessToken, String refreshToken, long expiresIn) {
}
