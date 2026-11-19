package com.offerdesk.module.admin.auth.security;

import com.offerdesk.common.security.AesGcmCipher;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * MFA 密钥的静态加密，保证 {@code mfa_secret_ref} 即使泄露数据库也拿不到 TOTP 密钥。
 *
 * <p>密钥由 {@code offerdesk.admin.jwt.secret} 加固定盐派生；密文格式为
 * Base64Url(nonce(12) || 密文 || tag(16))，不带前缀。轮换 JWT 密钥后旧 MFA
 * 绑定会解密失败，需要管理员重新绑定。
 */
@Component
public class MfaSecretCipher {

    private static final String SALT = "offerdesk:mfa:v1:";

    private final AesGcmCipher delegate;

    public MfaSecretCipher(@Value("${offerdesk.admin.jwt.secret}") String adminJwtSecret) {
        this.delegate = new AesGcmCipher(adminJwtSecret, SALT, null, false, "MFA 密钥加密失败");
    }

    public String encrypt(String plainSecret) {
        return delegate.encrypt(plainSecret);
    }

    /**
     * 解密失败或密文损坏时返回 null；调用方应要求管理员重新绑定，而不是返回 500。
     */
    public String decrypt(String stored) {
        return delegate.decrypt(stored);
    }
}
