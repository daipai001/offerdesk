package com.offerdesk.config;

import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CorsPropertiesTest {

    @Test
    void defaultOriginsKeepLocalDevelopmentWorking() {
        CorsProperties properties = new CorsProperties();
        assertArrayEquals(new String[]{
                "http://localhost",
                "http://localhost:*",
                "http://127.0.0.1",
                "http://127.0.0.1:*"
        }, properties.originPatterns());
    }

    @Test
    void trimsConfiguredOriginsAndDropsBlankEntries() {
        CorsProperties properties = new CorsProperties();
        properties.setAllowedOrigins(List.of(
                " https://admin.example.com ",
                "",
                "  ",
                "https://*.example.com"));

        assertArrayEquals(new String[]{
                "https://admin.example.com",
                "https://*.example.com"
        }, properties.originPatterns());
    }

    @Test
    void emptyConfigurationFallsBackToLocalDefaults() {
        CorsProperties properties = new CorsProperties();
        properties.setAllowedOrigins(List.of("", " "));
        assertTrue(properties.originPatterns().length >= 2);
    }

    @Test
    void nullConfigurationFallsBackToLocalDefaults() {
        CorsProperties properties = new CorsProperties();
        properties.setAllowedOrigins(null);
        assertTrue(properties.originPatterns().length >= 2);
    }
}
