package com.offerdesk.module.admin.auth.security;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * MFA 密钥的静态加密：库里的 mfa_secret_ref 只存 AES-GCM 密文，泄露数据库也拿不到 TOTP 密钥。
 *
 * <p>密钥由 offerdesk.admin.jwt.secret 加固定盐派生（SHA-256），不额外引入配置项。
 * 代价是：轮换管理端 JWT 密钥会让已有 MFA 绑定解不开，需要清空 mfa_secret_ref 重新绑定；
 * README 里有对应的运维说明。密文格式为 Base64Url(nonce(12) || 密文 || tag(16))，
 * 长度稳定在 80 字符以内，能放进 VARCHAR(128)。
 */
@Component
public class MfaSecretCipher {

    private static final String SALT = "offerdesk:mfa:v1:";
    private static final int NONCE_LENGTH = 12;
    private static final int TAG_BITS = 128;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final SecretKeySpec key;

    public MfaSecretCipher(@Value("${offerdesk.admin.jwt.secret}") String adminJwtSecret) {
        byte[] material = (SALT + (adminJwtSecret == null ? "" : adminJwtSecret))
                .getBytes(StandardCharsets.UTF_8);
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(material);
            this.key = new SecretKeySpec(digest, "AES");
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("SHA-256 不可用", ex);
        }
    }

    public String encrypt(String plainSecret) {
        byte[] nonce = new byte[NONCE_LENGTH];
        RANDOM.nextBytes(nonce);
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, nonce));
            byte[] cipherText = cipher.doFinal(plainSecret.getBytes(StandardCharsets.UTF_8));
            byte[] payload = ByteBuffer.allocate(nonce.length + cipherText.length)
                    .put(nonce).put(cipherText).array();
            return Base64.getUrlEncoder().withoutPadding().encodeToString(payload);
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("MFA 密钥加密失败", ex);
        }
    }

    /**
     * 解密库里的密文；密钥轮换后老密文会解不开，按「未绑定」处理（返回 null），
     * 由管理员走重置流程重新绑定，而不是把 500 抛给登录页。
     */
    public String decrypt(String stored) {
        if (stored == null || stored.isBlank()) {
            return null;
        }
        try {
            byte[] payload = Base64.getUrlDecoder().decode(stored);
            if (payload.length <= NONCE_LENGTH) {
                return null;
            }
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key,
                    new GCMParameterSpec(TAG_BITS, payload, 0, NONCE_LENGTH));
            byte[] plain = cipher.doFinal(payload, NONCE_LENGTH, payload.length - NONCE_LENGTH);
            return new String(plain, StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | IllegalArgumentException ex) {
            return null;
        }
    }
}
