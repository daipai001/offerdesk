package com.offerdesk.common.security;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class OutboundUrlValidatorTest {

    @Test
    void acceptsPublicHttpUrl() {
        assertDoesNotThrow(() -> OutboundUrlValidator.requirePublicHttpUrl("https://api.deepseek.com/v1"));
    }

    @Test
    void rejectsLoopbackPrivateAndMetadataHosts() {
        assertThrows(IllegalArgumentException.class,
                () -> OutboundUrlValidator.requirePublicHttpUrl("http://127.0.0.1:8080"));
        assertThrows(IllegalArgumentException.class,
                () -> OutboundUrlValidator.requirePublicHttpUrl("http://10.0.0.8/v1"));
        assertThrows(IllegalArgumentException.class,
                () -> OutboundUrlValidator.requirePublicHttpUrl("http://192.168.1.10/v1"));
        assertThrows(IllegalArgumentException.class,
                () -> OutboundUrlValidator.requirePublicHttpUrl("http://169.254.169.254/latest/meta-data"));
        assertThrows(IllegalArgumentException.class,
                () -> OutboundUrlValidator.requirePublicHttpUrl("http://localhost:11434/v1"));
        assertThrows(IllegalArgumentException.class,
                () -> OutboundUrlValidator.requirePublicHttpUrl("http://service.internal/v1"));
    }

    @Test
    void rejectsNonHttpSchemes() {
        assertThrows(IllegalArgumentException.class,
                () -> OutboundUrlValidator.requirePublicHttpUrl("file:///etc/passwd"));
        assertThrows(IllegalArgumentException.class,
                () -> OutboundUrlValidator.requirePublicHttpUrl("ftp://example.com/file"));
    }
}
