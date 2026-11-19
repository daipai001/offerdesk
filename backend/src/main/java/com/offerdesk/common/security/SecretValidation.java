package com.offerdesk.common.security;

import java.util.Set;

/** 启动期密钥校验：拒绝仓库示例值，避免把 .env.example 原样带到生产。 */
public final class SecretValidation {

    private static final Set<String> PLACEHOLDERS = Set.of(
            "replace-with-at-least-32-bytes-of-random-text",
            "replace-with-another-32-bytes-of-random-text",
            "change-me",
            "change-me-user-secret-at-least-32-bytes",
            "change-me-admin-secret-at-least-32-bytes");

    private SecretValidation() {
    }

    public static void rejectPlaceholder(String secret, String name) {
        if (secret != null && PLACEHOLDERS.contains(secret.trim())) {
            throw new IllegalStateException(name + " 仍是示例值，请通过环境变量注入随机密钥");
        }
    }
}
