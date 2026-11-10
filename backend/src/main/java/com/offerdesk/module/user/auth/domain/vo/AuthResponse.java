package com.offerdesk.module.user.auth.domain.vo;
import com.offerdesk.module.user.account.domain.vo.UserSummary;

/**
 * 登录 / 刷新令牌响应。expiresIn 单位为秒，只描述 access_token 有效期。
 */
public record AuthResponse(String accessToken, String refreshToken, long expiresIn, UserSummary user) {
}
