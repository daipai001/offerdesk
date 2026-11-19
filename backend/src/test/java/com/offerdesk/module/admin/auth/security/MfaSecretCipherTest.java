package com.offerdesk.module.admin.auth.security;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class MfaSecretCipherTest {

    private final MfaSecretCipher cipher = new MfaSecretCipher("test-admin-secret");

    @Test
    void encryptsAndDecryptsTotpSecret() {
        String encrypted = cipher.encrypt("JBSWY3DPEHPK3PXP");
        assertNotEquals("JBSWY3DPEHPK3PXP", encrypted);
        assertFalse(encrypted.startsWith("enc:v1:"));
        assertEquals("JBSWY3DPEHPK3PXP", cipher.decrypt(encrypted));
    }

    @Test
    void returnsNullForBrokenOrPlainTextValue() {
        assertNull(cipher.decrypt("not-base64!"));
        assertNull(cipher.decrypt("plain-secret"));
        assertNull(cipher.decrypt(null));
    }
}
