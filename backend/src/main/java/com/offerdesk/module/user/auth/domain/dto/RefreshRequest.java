package com.offerdesk.module.user.auth.domain.dto;

import jakarta.validation.constraints.NotBlank;
/**
 * 使用 refresh_token 刷新令牌请求。
 */
public record RefreshRequest(@NotBlank(message = "refresh_token 不能为空") String refreshToken) {
}
