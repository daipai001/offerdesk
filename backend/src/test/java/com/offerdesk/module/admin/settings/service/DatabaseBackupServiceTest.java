package com.offerdesk.module.admin.settings.service;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.offerdesk.common.backup.BackupOffsiteStore;
import com.offerdesk.common.security.BackupCipher;
import com.offerdesk.common.settings.service.SystemSettingsService;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.zip.GZIPInputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;

class DatabaseBackupServiceTest {

    @TempDir
    Path tempDir;

    @Test
    void cleanupExpiredUsesBackupDaysAndKeepsRecentFiles() throws Exception {
        Path old = tempDir.resolve("offerdesk-old.sql.gz");
        Path recent = tempDir.resolve("offerdesk-recent.sql.gz");
        Files.writeString(old, "old");
        Files.writeString(recent, "recent");
        Files.setLastModifiedTime(old, FileTime.from(Instant.now().minus(10, ChronoUnit.DAYS)));
        Files.setLastModifiedTime(recent, FileTime.from(Instant.now()));

        SystemSettingsService settings = mock(SystemSettingsService.class);
        when(settings.backupRetentionDays()).thenReturn(7);
        DatabaseBackupService service = new DatabaseBackupService(settings,
                "jdbc:mysql://127.0.0.1:3306/offerdesk", "root", "secret",
                "", "", "mysqldump", tempDir.toString(), 30, true,
                false, "", "test-admin-secret", BackupOffsiteStore.disabled());

        int deleted = service.cleanupExpired();

        assertEquals(1, deleted);
        assertTrue(Files.notExists(old));
        assertTrue(Files.exists(recent));
        assertEquals(1, service.list().size());
        assertFalse(service.offsiteEnabled());
    }

    @Test
    void cleanupExpiredDelegatesToOffsiteStore() {
        SystemSettingsService settings = mock(SystemSettingsService.class);
        when(settings.backupRetentionDays()).thenReturn(14);
        BackupOffsiteStore offsite = mock(BackupOffsiteStore.class);
        when(offsite.enabled()).thenReturn(true);
        when(offsite.cleanupExpired(14)).thenReturn(2);
        DatabaseBackupService service = new DatabaseBackupService(settings,
                "jdbc:mysql://127.0.0.1:3306/offerdesk", "root", "secret",
                "", "", "mysqldump", tempDir.toString(), 30, true,
                true, "", "test-admin-secret", offsite);

        int deleted = service.cleanupExpired();

        assertEquals(0, deleted);
        assertTrue(service.offsiteEnabled());
        verify(offsite).cleanupExpired(14);
    }

    @Test
    void cleanupExpiredIgnoresOffsiteCleanupFailure() {
        SystemSettingsService settings = mock(SystemSettingsService.class);
        when(settings.backupRetentionDays()).thenReturn(7);
        BackupOffsiteStore offsite = mock(BackupOffsiteStore.class);
        when(offsite.enabled()).thenReturn(true);
        doThrow(new IllegalStateException("oss down")).when(offsite).cleanupExpired(7);
        DatabaseBackupService service = new DatabaseBackupService(settings,
                "jdbc:mysql://127.0.0.1:3306/offerdesk", "root", "secret",
                "", "", "mysqldump", tempDir.toString(), 30, true,
                true, "", "test-admin-secret", offsite);

        assertEquals(0, service.cleanupExpired());
    }

    @Test
    void encryptedBackupIsGzipCompressed() throws Exception {
        byte[] sql = "CREATE TABLE demo (id BIGINT);\n".getBytes(StandardCharsets.UTF_8);
        Path raw = tempDir.resolve("raw.sql");
        Path target = tempDir.resolve("backup.sql.gz.enc");
        Files.write(raw, sql);
        BackupCipher cipher = new BackupCipher("test-backup-secret");

        DatabaseBackupService.writeBackup(raw, target, cipher);

        ByteArrayOutputStream decrypted = new ByteArrayOutputStream();
        try (InputStream input = Files.newInputStream(target)) {
            cipher.decrypt(input, decrypted);
        }
        try (GZIPInputStream gzip = new GZIPInputStream(
                new java.io.ByteArrayInputStream(decrypted.toByteArray()))) {
            assertArrayEquals(sql, gzip.readAllBytes());
        }
    }

    @Test
    void plainBackupIsGzipCompressed() throws Exception {
        byte[] sql = "CREATE TABLE demo (id BIGINT);\n".getBytes(StandardCharsets.UTF_8);
        Path raw = tempDir.resolve("raw.sql");
        Path target = tempDir.resolve("backup.sql.gz");
        Files.write(raw, sql);

        DatabaseBackupService.writeBackup(raw, target, null);

        try (GZIPInputStream gzip = new GZIPInputStream(Files.newInputStream(target))) {
            assertArrayEquals(sql, gzip.readAllBytes());
        }
    }

    @Test
    void offsiteBackupRequiresEncryption() {
        BackupOffsiteStore offsite = mock(BackupOffsiteStore.class);
        when(offsite.enabled()).thenReturn(true);
        SystemSettingsService settings = mock(SystemSettingsService.class);

        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> new DatabaseBackupService(settings,
                        "jdbc:mysql://127.0.0.1:3306/offerdesk", "root", "secret",
                        "", "", "mysqldump", tempDir.toString(), 30, true,
                        false, "", "test-admin-secret", offsite));

        assertTrue(error.getMessage().contains("DB_BACKUP_ENCRYPTION_ENABLED"));
    }

    @Test
    void backupUploadsEncryptedFileOffsiteAndCleansUp() throws Exception {
        Path script = fakeDumpScript();
        SystemSettingsService settings = mock(SystemSettingsService.class);
        when(settings.backupRetentionDays()).thenReturn(7);
        BackupOffsiteStore offsite = mock(BackupOffsiteStore.class);
        when(offsite.enabled()).thenReturn(true);
        DatabaseBackupService service = new DatabaseBackupService(settings,
                "jdbc:mysql://127.0.0.1:3306/offerdesk", "root", "",
                "", "", script.toString(), tempDir.resolve("backups").toString(), 30, true,
                true, "backup-key", "test-admin-secret", offsite);

        DatabaseBackupService.BackupResult result = service.backupNow("TEST");

        assertTrue(result.offsiteUploaded());
        assertTrue(result.fileName().endsWith(".sql.gz.enc"));
        Path local = tempDir.resolve("backups").resolve(result.fileName());
        assertTrue(Files.exists(local));
        verify(offsite).upload(eq(local), eq(result.fileName()));
        verify(offsite).cleanupExpired(7);
    }

    @Test
    void offsiteUploadFailureKeepsLocalBackupAndReportsError() throws Exception {
        Path script = fakeDumpScript();
        SystemSettingsService settings = mock(SystemSettingsService.class);
        BackupOffsiteStore offsite = mock(BackupOffsiteStore.class);
        when(offsite.enabled()).thenReturn(true);
        doThrow(new IllegalStateException("network down"))
                .when(offsite).upload(any(Path.class), anyString());
        DatabaseBackupService service = new DatabaseBackupService(settings,
                "jdbc:mysql://127.0.0.1:3306/offerdesk", "root", "",
                "", "", script.toString(), tempDir.resolve("backups").toString(), 30, true,
                true, "backup-key", "test-admin-secret", offsite);

        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> service.backupNow("TEST"));

        assertTrue(error.getMessage().contains("异地"));
        assertTrue(error.getMessage().contains("本地备份已生成"));
        ArgumentCaptor<Path> uploaded = ArgumentCaptor.forClass(Path.class);
        verify(offsite).upload(uploaded.capture(), anyString());
        assertTrue(Files.exists(uploaded.getValue()));
        verify(offsite, never()).cleanupExpired(anyInt());
    }

    private Path fakeDumpScript() throws IOException {
        boolean windows = System.getProperty("os.name", "")
                .toLowerCase(java.util.Locale.ROOT).contains("win");
        Path script = tempDir.resolve(windows ? "fake-dump.cmd" : "fake-dump.sh");
        if (windows) {
            Files.writeString(script, "@echo off\r\necho CREATE TABLE demo (id BIGINT);\r\n");
        } else {
            Files.writeString(script, "#!/bin/sh\necho 'CREATE TABLE demo (id BIGINT);'\n");
            assertTrue(script.toFile().setExecutable(true));
        }
        return script;
    }
}
