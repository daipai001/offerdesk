package com.offerdesk.common.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 系统设置中敏感值（模型 API Key）的静态加密。
 *
 * <p>使用 AES-GCM，密文格式为 {@code enc:v1:Base64Url(nonce || 密文 || tag)}。
 * 密钥由 {@code offerdesk.admin.jwt.secret} 加固定盐派生；轮换 JWT 密钥会导致旧密文
 * 无法解密，需要在管理端重新保存模型密钥。
 */
@Component
public class SettingsSecretCipher {

    public static final String PREFIX = "enc:v1:";
    private static final String SALT = "offerdesk:settings:secret:v1:";

    private final AesGcmCipher delegate;

    public SettingsSecretCipher(@Value("${offerdesk.admin.jwt.secret}") String adminJwtSecret) {
        this.delegate = new AesGcmCipher(adminJwtSecret, SALT, PREFIX, true, "系统设置加密失败");
    }

    public String encrypt(String plain) {
        if (plain == null || plain.isBlank()) {
            throw new IllegalArgumentException("加密值不能为空");
        }
        return delegate.encrypt(plain);
    }

    /**
     * 解密；兼容历史明文。密文损坏或密钥不匹配时返回 null，由调用方降级处理。
     */
    public String decrypt(String stored) {
        return delegate.decrypt(stored);
    }

    public boolean isEncrypted(String stored) {
        return delegate.isEncrypted(stored);
    }
}
