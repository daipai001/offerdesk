package com.offerdesk.common.security;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SettingsSecretCipherTest {

    private final SettingsSecretCipher cipher = new SettingsSecretCipher("test-admin-secret");

    @Test
    void encryptsAndDecryptsSecret() {
        String encrypted = cipher.encrypt("sk-test-123456");
        assertTrue(encrypted.startsWith(SettingsSecretCipher.PREFIX));
        assertNotEquals("sk-test-123456", encrypted);
        assertEquals("sk-test-123456", cipher.decrypt(encrypted));
    }

    @Test
    void usesRandomNonceForSameSecret() {
        String first = cipher.encrypt("same-secret");
        String second = cipher.encrypt("same-secret");
        assertNotEquals(first, second);
        assertEquals("same-secret", cipher.decrypt(first));
        assertEquals("same-secret", cipher.decrypt(second));
    }

    @Test
    void keepsLegacyPlaintextReadable() {
        assertEquals("legacy-plain-key", cipher.decrypt("legacy-plain-key"));
        assertFalse(cipher.isEncrypted("legacy-plain-key"));
    }

    @Test
    void returnsNullForBrokenCiphertext() {
        assertNull(cipher.decrypt("enc:v1:not-base64"));
        assertNull(cipher.decrypt("enc:v1:"));
        assertNull(cipher.decrypt(null));
    }
}
