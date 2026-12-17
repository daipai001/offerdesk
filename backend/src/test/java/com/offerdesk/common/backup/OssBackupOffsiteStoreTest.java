package com.offerdesk.common.backup;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.aliyun.oss.OSS;
import com.aliyun.oss.model.ListObjectsRequest;
import com.aliyun.oss.model.OSSObjectSummary;
import com.aliyun.oss.model.ObjectListing;
import com.aliyun.oss.model.ObjectMetadata;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;

class OssBackupOffsiteStoreTest {

    @TempDir
    Path tempDir;

    @Test
    void uploadUsesPrefixedKeyAndMetadata() throws Exception {
        OSS oss = mock(OSS.class);
        OssBackupOffsiteStore store = new OssBackupOffsiteStore(oss, "backup-bucket", "backups/");
        Path file = tempDir.resolve("offerdesk-20261217-032000.sql.gz.enc");
        Files.writeString(file, "encrypted");

        store.upload(file, file.getFileName().toString());

        ArgumentCaptor<ObjectMetadata> metadata = ArgumentCaptor.forClass(ObjectMetadata.class);
        verify(oss).putObject(eq("backup-bucket"),
                eq("backups/offerdesk-20261217-032000.sql.gz.enc"),
                any(InputStream.class), metadata.capture());
        assertEquals(9L, metadata.getValue().getContentLength());
        assertEquals("application/octet-stream", metadata.getValue().getContentType());
        assertEquals(9L, Files.size(file));
        assertTrue(store.enabled());
    }

    @Test
    void uploadRejectsUnsafeFileName() {
        OssBackupOffsiteStore store = new OssBackupOffsiteStore(mock(OSS.class), "b", "backups/");

        assertThrows(IllegalArgumentException.class,
                () -> store.upload(tempDir.resolve("x"), "../offerdesk-x.sql.gz.enc"));
    }

    @Test
    void uploadFailureIsWrapped() throws Exception {
        OSS oss = mock(OSS.class);
        Path file = tempDir.resolve("offerdesk-x.sql.gz.enc");
        Files.writeString(file, "data");
        doThrow(new RuntimeException("denied"))
                .when(oss).putObject(anyString(), anyString(), any(InputStream.class), any(ObjectMetadata.class));
        OssBackupOffsiteStore store = new OssBackupOffsiteStore(oss, "bucket", "backups/");

        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> store.upload(file, file.getFileName().toString()));

        assertTrue(error.getMessage().contains("OSS 备份上传失败"));
        assertTrue(error.getMessage().contains("denied"));
    }

    @Test
    void cleanupExpiredDeletesOnlyOldBackupObjects() {
        OSS oss = mock(OSS.class);
        OSSObjectSummary expired = summary("backups/offerdesk-old.sql.gz.enc",
                new Date(Instant.now().minus(10, ChronoUnit.DAYS).toEpochMilli()));
        OSSObjectSummary recent = summary("backups/offerdesk-recent.sql.gz.enc", new Date());
        OSSObjectSummary unrelated = summary("backups/notes.txt",
                new Date(Instant.now().minus(20, ChronoUnit.DAYS).toEpochMilli()));
        OSSObjectSummary nested = summary("backups/nested/offerdesk-old.sql.gz",
                new Date(Instant.now().minus(20, ChronoUnit.DAYS).toEpochMilli()));
        ObjectListing listing = mock(ObjectListing.class);
        when(listing.getObjectSummaries()).thenReturn(List.of(expired, recent, unrelated, nested));
        when(listing.isTruncated()).thenReturn(false);
        when(oss.listObjects(any(ListObjectsRequest.class))).thenReturn(listing);
        OssBackupOffsiteStore store = new OssBackupOffsiteStore(oss, "bucket", "backups/");

        int deleted = store.cleanupExpired(7);

        assertEquals(1, deleted);
        verify(oss).deleteObject("bucket", "backups/offerdesk-old.sql.gz.enc");
        verify(oss, never()).deleteObject("bucket", "backups/offerdesk-recent.sql.gz.enc");
        verify(oss, never()).deleteObject("bucket", "backups/notes.txt");
        verify(oss, never()).deleteObject("bucket", "backups/nested/offerdesk-old.sql.gz");
    }

    @Test
    void cleanupExpiredPaginatesAndWrapsFailure() {
        OSS oss = mock(OSS.class);
        when(oss.listObjects(any(ListObjectsRequest.class)))
                .thenThrow(new RuntimeException("oss unavailable"));
        OssBackupOffsiteStore store = new OssBackupOffsiteStore(oss, "bucket", "backups/");

        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> store.cleanupExpired(7));

        assertTrue(error.getMessage().contains("OSS 过期备份清理失败"));
    }

    private static OSSObjectSummary summary(String key, Date modified) {
        OSSObjectSummary summary = mock(OSSObjectSummary.class);
        when(summary.getKey()).thenReturn(key);
        when(summary.getLastModified()).thenReturn(modified);
        return summary;
    }
}
