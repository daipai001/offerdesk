package com.offerdesk.common.dictionary;

import com.fasterxml.jackson.databind.JsonNode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReloadableJsonTest {

    @TempDir
    Path tempDir;

    @AfterEach
    void clearProperty() {
        System.clearProperty("offerdesk.dictionary.dir");
    }

    @Test
    void readsExternalFileBeforeClasspath() throws Exception {
        Files.writeString(tempDir.resolve("sample.json"), "{\"value\":42}", StandardCharsets.UTF_8);
        System.setProperty("offerdesk.dictionary.dir", tempDir.toString());

        JsonNode node = ReloadableJson.read("sample.json", "/data/keywords.json");

        assertEquals(42, node.path("value").asInt());
    }

    @Test
    void fallsBackToClasspathWhenExternalFileIsMissing() {
        System.setProperty("offerdesk.dictionary.dir", tempDir.toString());

        JsonNode node = ReloadableJson.read("missing.json", "/data/keywords.json");

        assertNotNull(node);
        assertTrue(node.path("skillWords").isArray());
    }
}
