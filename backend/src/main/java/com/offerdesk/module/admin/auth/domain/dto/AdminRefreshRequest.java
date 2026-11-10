package com.offerdesk.module.admin.auth.domain.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 刷新管理端访问令牌（契约 POST /admin/auth/refresh，不需要 Bearer 头）。
 */
public record AdminRefreshRequest(@NotBlank(message = "refresh_token 必填") String refreshToken) {
}
