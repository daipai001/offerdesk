package com.offerdesk.module.admin.auth.security;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * TOTP 正确性用 RFC 6238 官方测试向量校验（SHA1 密钥 + 6 位截断）。
 * 这些向量错了，用户 App 里生成的码就永远对不上。
 */
class TotpServiceTest {

    private final TotpService totpService = new TotpService();
    /** RFC 6238 的种子 "12345678901234567890" 对应的 Base32。 */
    private static final String SECRET = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ";

    @Test
    void matchesRfc6238Vectors() {
        assertEquals("287082", totpService.codeAt(SECRET, 59L));
        assertEquals("081804", totpService.codeAt(SECRET, 1111111109L));
        assertEquals("050471", totpService.codeAt(SECRET, 1111111111L));
        assertEquals("005924", totpService.codeAt(SECRET, 1234567890L));
        assertEquals("279037", totpService.codeAt(SECRET, 2000000000L));
        assertEquals("353130", totpService.codeAt(SECRET, 20000000000L));
    }

    @Test
    void generatedSecretIsValidBase32AndVerifiable() {
        String secret = totpService.newSecret();
        assertEquals(32, secret.length());
        long now = System.currentTimeMillis() / 1000;
        assertTrue(totpService.verify(secret, totpService.codeAt(secret, now)));
        assertFalse(totpService.verify(secret, "000000"));
        assertFalse(totpService.verify(secret, "12345"));
        assertFalse(totpService.verify(secret, "abcdef"));
        assertFalse(totpService.verify(secret, null));
    }

    @Test
    void otpauthUrlCarriesIssuerAndSecret() {
        String url = totpService.otpauthUrl("OfferDesk", "ops@offerdesk.local", SECRET);
        assertTrue(url.startsWith("otpauth://totp/OfferDesk%3Aops%40offerdesk.local?secret=" + SECRET));
        assertTrue(url.contains("issuer=OfferDesk"));
    }
}
