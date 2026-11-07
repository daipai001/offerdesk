package com.offerdesk.common.security;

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
 * 系统设置里敏感值（模型 API Key）的静态加密。
 *
 * <p>使用 AES-GCM，密文格式为 {@code enc:v1:Base64Url(nonce || 密文 || tag)}。
 * 密钥由 {@code offerdesk.admin.jwt.secret} 加固定盐派生（SHA-256），不额外引入配置项。
 * 轮换管理端 JWT 密钥会导致旧密文无法解密，需要在设置页重新保存模型密钥。</p>
 *
 * <p>decrypt 兼容早期直接存明文的数据；下次保存密钥时会自动转成密文。</p>
 */
@Component
public class SettingsSecretCipher {

    public static final String PREFIX = "enc:v1:";
    private static final String SALT = "offerdesk:settings:secret:v1:";
    private static final int NONCE_LENGTH = 12;
    private static final int TAG_BITS = 128;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final SecretKeySpec key;

    public SettingsSecretCipher(@Value("${offerdesk.admin.jwt.secret}") String adminJwtSecret) {
        byte[] material = (SALT + (adminJwtSecret == null ? "" : adminJwtSecret))
                .getBytes(StandardCharsets.UTF_8);
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(material);
            this.key = new SecretKeySpec(digest, "AES");
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("SHA-256 不可用", ex);
        }
    }

    public String encrypt(String plain) {
        if (plain == null || plain.isBlank()) {
            throw new IllegalArgumentException("敏感值不能为空");
        }
        byte[] nonce = new byte[NONCE_LENGTH];
        RANDOM.nextBytes(nonce);
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, nonce));
            byte[] cipherText = cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            byte[] payload = ByteBuffer.allocate(nonce.length + cipherText.length)
                    .put(nonce).put(cipherText).array();
            return PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(payload);
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("敏感配置加密失败", ex);
        }
    }

    /**
     * 解密；兼容旧版本明文。密文损坏或密钥轮换后返回 null，由调用方决定回退策略。
     */
    public String decrypt(String stored) {
        if (stored == null || stored.isBlank()) {
            return null;
        }
        if (!stored.startsWith(PREFIX)) {
            return stored;
        }
        try {
            byte[] payload = Base64.getUrlDecoder().decode(stored.substring(PREFIX.length()));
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

    public boolean isEncrypted(String stored) {
        return stored != null && stored.startsWith(PREFIX);
    }
}
