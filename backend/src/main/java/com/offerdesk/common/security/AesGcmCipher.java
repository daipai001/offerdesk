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

/**
 * AES-GCM 字符串加解密底座。
 *
 * <p>密文格式固定为 {@code prefix + Base64Url(nonce(12) || cipherText || tag(16))}。
 * 盐值、前缀由调用方传入，不能随意修改，否则历史密文无法解密。
 */
public final class AesGcmCipher {

    private static final int NONCE_LENGTH = 12;
    private static final int TAG_BITS = 128;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final SecretKeySpec key;
    private final String prefix;
    private final boolean allowPlaintext;
    private final String encryptErrorMessage;

    public AesGcmCipher(String secret, String salt, String prefix, boolean allowPlaintext,
            String encryptErrorMessage) {
        byte[] material = (salt + (secret == null ? "" : secret)).getBytes(StandardCharsets.UTF_8);
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(material);
            this.key = new SecretKeySpec(digest, "AES");
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("SHA-256 不可用", ex);
        }
        this.prefix = prefix;
        this.allowPlaintext = allowPlaintext;
        this.encryptErrorMessage = encryptErrorMessage;
    }

    public String encrypt(String plain) {
        if (plain == null) {
            throw new IllegalArgumentException("加密值不能为空");
        }
        byte[] nonce = new byte[NONCE_LENGTH];
        RANDOM.nextBytes(nonce);
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, nonce));
            byte[] cipherText = cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            byte[] payload = ByteBuffer.allocate(nonce.length + cipherText.length)
                    .put(nonce).put(cipherText).array();
            String encoded = Base64.getUrlEncoder().withoutPadding().encodeToString(payload);
            return prefix == null ? encoded : prefix + encoded;
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException(encryptErrorMessage, ex);
        }
    }

    /** 解密失败返回 null，由调用方决定降级或提示；不把底层异常抛给接口。 */
    public String decrypt(String stored) {
        if (stored == null || stored.isBlank()) {
            return null;
        }
        String encoded = stored;
        if (prefix != null) {
            if (!stored.startsWith(prefix)) {
                return allowPlaintext ? stored : null;
            }
            encoded = stored.substring(prefix.length());
        }
        try {
            byte[] payload = Base64.getUrlDecoder().decode(encoded);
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
        return prefix != null && stored != null && stored.startsWith(prefix);
    }
}
