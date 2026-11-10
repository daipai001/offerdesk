package com.offerdesk.module.admin.auth.domain.vo;

import java.util.List;

/**
 * 管理端当前登录者信息。
 *
 * <p>不返回 password_hash、mfa_secret_ref 等任何敏感字段；
 * roles / permissions 直接来自 RBAC 三张表，前端按权限码控制按钮可见性，
 * 但真正的拦截仍在后端做，前端只负责体验。
 */
public record AdminProfileVO(
        String id,
        String email,
        String displayName,
        List<String> roles,
        List<String> permissions,
        boolean mfaEnabled) {
}