package com.offerdesk.common.storage;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

class LocalFileStorageTest {

    @TempDir
    Path tempDir;

    @Test
    void storesReadsAndDeletesByPrefix() throws Exception {
        LocalFileStorage storage = new LocalFileStorage(tempDir.toString(), "/media/test/");
        byte[] content = "hello".getBytes(StandardCharsets.UTF_8);

        String url = storage.put("58-a.txt", new ByteArrayInputStream(content), content.length, "text/plain");

        assertThat(url).isEqualTo("/media/test/58-a.txt");
        assertThat(storage.exists("58-a.txt")).isTrue();
        assertThat(storage.size("58-a.txt")).isEqualTo(content.length);
        try (var input = storage.open("58-a.txt")) {
            assertThat(input.readAllBytes()).isEqualTo(content);
        }
        assertThat(storage.keyFromUrl(url)).isEqualTo("58-a.txt");
        assertThat(storage.keyFromUrl("https://example.com/58-a.txt")).isNull();

        storage.deletePrefix("58-");
        assertThat(storage.exists("58-a.txt")).isFalse();
    }

    @Test
    void rejectsPathTraversal() {
        LocalFileStorage storage = new LocalFileStorage(tempDir.toString(), null);
        assertThrows(StorageException.class, () -> storage.exists("../outside.txt"));
    }
}
