package com.offerdesk.common.security;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import javax.crypto.Cipher;
import javax.crypto.CipherInputStream;
import javax.crypto.CipherOutputStream;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * 数据库备份文件的流式 AES-GCM 加解密。
 *
 * <p>文件格式：{@code nonce(12) || ciphertext || tag(16)}。使用流式 API，
 * 不会把整个 mysqldump 读入内存；密钥由 {@code salt + secret} 做 SHA-256 派生。
 */
public final class BackupCipher {

    private static final String SALT = "offerdesk:backup:v1:";
    private static final int NONCE_LENGTH = 12;
    private static final int TAG_BITS = 128;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final SecretKeySpec key;

    public BackupCipher(String secret) {
        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException("备份加密密钥不能为空");
        }
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest((SALT + secret).getBytes(StandardCharsets.UTF_8));
            this.key = new SecretKeySpec(digest, "AES");
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("SHA-256 不可用", ex);
        }
    }

    public void encrypt(InputStream input, OutputStream output) throws IOException {
        byte[] nonce = new byte[NONCE_LENGTH];
        RANDOM.nextBytes(nonce);
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, nonce));
            output.write(nonce);
            try (CipherOutputStream encrypted = new CipherOutputStream(output, cipher)) {
                input.transferTo(encrypted);
            }
        } catch (GeneralSecurityException ex) {
            throw new IOException("备份加密失败", ex);
        }
    }

    public void decrypt(InputStream input, OutputStream output) throws IOException {
        byte[] nonce = input.readNBytes(NONCE_LENGTH);
        if (nonce.length != NONCE_LENGTH) {
            throw new IOException("备份文件格式非法：缺少 nonce");
        }
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, nonce));
            try (CipherInputStream decrypted = new CipherInputStream(input, cipher)) {
                decrypted.transferTo(output);
            }
        } catch (GeneralSecurityException ex) {
            throw new IOException("备份解密失败", ex);
        }
    }

    /**
     * 运维入口：
     * <ul>
     *   <li>解密（默认）：{@code BackupCipher <in> <out> <secret>}</li>
     *   <li>加密：{@code BackupCipher --encrypt <in> <out> <secret>}</li>
     * </ul>
     */
    public static void main(String[] args) throws Exception {
        boolean encrypt = args.length == 4 && "--encrypt".equals(args[0]);
        int offset = encrypt ? 1 : 0;
        if (args.length != offset + 3) {
            System.err.println("usage: BackupCipher [--encrypt] <input-file> <output-file> <secret>");
            System.exit(2);
        }
        try (InputStream input = Files.newInputStream(Path.of(args[offset]));
                OutputStream output = Files.newOutputStream(Path.of(args[offset + 1]))) {
            BackupCipher cipher = new BackupCipher(args[offset + 2]);
            if (encrypt) {
                cipher.encrypt(input, output);
            } else {
                cipher.decrypt(input, output);
            }
        }
    }
}
