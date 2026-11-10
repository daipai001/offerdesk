package com.offerdesk.module.admin.auth.security;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Service;

/**
 * TOTP（RFC 6238）实现：给管理端登录加第二因素，不依赖短信网关。
 *
 * <p>约定：
 * <ol>
 *   <li>密钥 20 字节，用 Base32 展示，用户手动输入到 Google Authenticator / 1Password 等 App；</li>
 *   <li>HMAC-SHA1、30 秒步长、6 位数字，与主流 Authenticator 默认参数一致；</li>
 *   <li>校验放宽 ±1 个步长（时钟偏差容忍 30 秒），比较用常量时间，避免按位试探。</li>
 * </ol>
 * 短信验证码需要接运营商 API，这里刻意不做。
 */
@Service
public class TotpService {

    private static final String BASE32_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
    private static final int SECRET_BYTES = 20;
    private static final int CODE_DIGITS = 6;
    private static final long STEP_SECONDS = 30;
    /** 允许的步长偏差：当前 ±1，即前后各 30 秒。 */
    private static final int WINDOW_STEPS = 1;
    private static final SecureRandom RANDOM = new SecureRandom();

    /** 生成新密钥并以 Base32（无填充）返回。 */
    public String newSecret() {
        byte[] bytes = new byte[SECRET_BYTES];
        RANDOM.nextBytes(bytes);
        return base32Encode(bytes);
    }

    /** 供 Authenticator 扫码/手输的 otpauth 链接；前端不引二维码库，直接展示字符串。 */
    public String otpauthUrl(String issuer, String account, String secret) {
        return "otpauth://totp/" + urlEncode(issuer + ":" + account)
                + "?secret=" + secret
                + "&issuer=" + urlEncode(issuer)
                + "&digits=" + CODE_DIGITS
                + "&period=" + STEP_SECONDS;
    }

    /** 校验用户输入的 6 位码，允许 ±1 个时间步长。 */
    public boolean verify(String secret, String code) {
        if (secret == null || code == null) {
            return false;
        }
        String normalized = code.replace(" ", "").trim();
        if (normalized.length() != CODE_DIGITS || !normalized.chars().allMatch(Character::isDigit)) {
            return false;
        }
        long counter = Instant.now().getEpochSecond() / STEP_SECONDS;
        byte[] expected = normalized.getBytes(StandardCharsets.US_ASCII);
        boolean matched = false;
        for (long offset = -WINDOW_STEPS; offset <= WINDOW_STEPS; offset++) {
            // codeAt 接收的是秒，这里 counter 是步数，乘回去再交给它统一换算
            byte[] candidate = codeAt(secret, (counter + offset) * STEP_SECONDS)
                    .getBytes(StandardCharsets.US_ASCII);
            // 不提前 return：即使命中，也把窗口内所有候选取值比较一遍
            matched |= MessageDigest.isEqual(candidate, expected);
        }
        return matched;
    }

    /** 计算某个时间点（秒）的 6 位码；公开只为单测能对 RFC 6238 向量。 */
    public String codeAt(String secret, long epochSecond) {
        byte[] key = base32Decode(secret);
        long counter = epochSecond / STEP_SECONDS;
        byte[] data = new byte[8];
        for (int i = 7; i >= 0; i--) {
            data[i] = (byte) (counter & 0xFF);
            counter >>>= 8;
        }
        try {
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(key, "HmacSHA1"));
            byte[] hash = mac.doFinal(data);
            int offset = hash[hash.length - 1] & 0x0F;
            int binary = ((hash[offset] & 0x7F) << 24)
                    | ((hash[offset + 1] & 0xFF) << 16)
                    | ((hash[offset + 2] & 0xFF) << 8)
                    | (hash[offset + 3] & 0xFF);
            return String.format(java.util.Locale.ROOT, "%06d", binary % 1_000_000);
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("HMAC-SHA1 不可用", ex);
        }
    }

    // ------------------------------------------------------------------

    private static String base32Encode(byte[] bytes) {
        StringBuilder builder = new StringBuilder((bytes.length * 8 + 4) / 5);
        int buffer = 0;
        int bits = 0;
        for (byte value : bytes) {
            buffer = (buffer << 8) | (value & 0xFF);
            bits += 8;
            while (bits >= 5) {
                builder.append(BASE32_ALPHABET.charAt((buffer >> (bits - 5)) & 0x1F));
                bits -= 5;
            }
        }
        if (bits > 0) {
            builder.append(BASE32_ALPHABET.charAt((buffer << (5 - bits)) & 0x1F));
        }
        return builder.toString();
    }

    private static byte[] base32Decode(String secret) {
        String value = secret.replace("=", "").replace(" ", "").toUpperCase();
        int buffer = 0;
        int bits = 0;
        byte[] result = new byte[value.length() * 5 / 8];
        int index = 0;
        for (int i = 0; i < value.length(); i++) {
            int digit = BASE32_ALPHABET.indexOf(value.charAt(i));
            if (digit < 0) {
                throw new IllegalArgumentException("MFA 密钥不是合法的 Base32");
            }
            buffer = (buffer << 5) | digit;
            bits += 5;
            if (bits >= 8) {
                result[index++] = (byte) ((buffer >> (bits - 8)) & 0xFF);
                bits -= 8;
            }
        }
        return result;
    }

    private static String urlEncode(String value) {
        try {
            return java.net.URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }
}
