package com.offerdesk.module.admin.settings.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

import com.offerdesk.common.settings.service.SystemSettingsService;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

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

        SystemSettingsService settings = org.mockito.Mockito.mock(SystemSettingsService.class);
        when(settings.backupRetentionDays()).thenReturn(7);
        DatabaseBackupService service = new DatabaseBackupService(settings,
                "jdbc:mysql://127.0.0.1:3306/offerdesk", "root", "secret",
                "", "", "mysqldump", tempDir.toString(), 30, true,
                false, "", "test-admin-secret");

        int deleted = service.cleanupExpired();

        assertEquals(1, deleted);
        assertTrue(Files.notExists(old));
        assertTrue(Files.exists(recent));
        assertEquals(1, service.list().size());
    }
}
