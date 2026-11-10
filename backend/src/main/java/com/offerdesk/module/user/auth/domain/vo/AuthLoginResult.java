package com.offerdesk.module.user.auth.domain.vo;

import com.offerdesk.module.user.account.domain.entity.UserEntity;
import com.offerdesk.module.user.auth.security.JwtService;

/** 微信登录结果：令牌对与登录用户。 */
public record AuthLoginResult(JwtService.TokenPair tokens, UserEntity user) {
}
