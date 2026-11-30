package com.offerdesk.common.security;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class BackupCipherTest {

    @TempDir
    Path tempDir;

    @Test
    void encryptsAndDecryptsStreamingBackup() throws Exception {
        byte[] plain = "CREATE TABLE demo (id BIGINT);\n".getBytes(StandardCharsets.UTF_8);
        BackupCipher cipher = new BackupCipher("backup-secret");
        ByteArrayOutputStream encrypted = new ByteArrayOutputStream();
        cipher.encrypt(new ByteArrayInputStream(plain), encrypted);
        assertNotEquals(new String(plain, StandardCharsets.UTF_8),
                new String(encrypted.toByteArray(), StandardCharsets.UTF_8));

        ByteArrayOutputStream decrypted = new ByteArrayOutputStream();
        cipher.decrypt(new ByteArrayInputStream(encrypted.toByteArray()), decrypted);
        assertEquals(new String(plain, StandardCharsets.UTF_8),
                new String(decrypted.toByteArray(), StandardCharsets.UTF_8));
    }

    @Test
    void wrongKeyCannotDecrypt() throws Exception {
        ByteArrayOutputStream encrypted = new ByteArrayOutputStream();
        new BackupCipher("key-one").encrypt(
                new ByteArrayInputStream("data".getBytes(StandardCharsets.UTF_8)), encrypted);

        assertThrows(Exception.class, () -> new BackupCipher("key-two")
                .decrypt(new ByteArrayInputStream(encrypted.toByteArray()), new ByteArrayOutputStream()));
    }

    @Test
    void commandLineCanEncryptAndDecrypt() throws Exception {
        Path plain = tempDir.resolve("plain.sql.gz");
        Path encrypted = tempDir.resolve("backup.sql.gz.enc");
        Path decrypted = tempDir.resolve("decrypted.sql.gz");
        byte[] content = "CREATE TABLE demo (id BIGINT);\n".getBytes(StandardCharsets.UTF_8);
        Files.write(plain, content);

        BackupCipher.main(new String[]{"--encrypt", plain.toString(), encrypted.toString(), "secret"});
        BackupCipher.main(new String[]{encrypted.toString(), decrypted.toString(), "secret"});

        assertArrayEquals(content, Files.readAllBytes(decrypted));
    }
}
