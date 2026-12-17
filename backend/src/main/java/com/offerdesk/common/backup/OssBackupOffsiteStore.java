package com.offerdesk.common.backup;

import com.aliyun.oss.OSS;
import com.aliyun.oss.model.ListObjectsRequest;
import com.aliyun.oss.model.OSSObjectSummary;
import com.aliyun.oss.model.ObjectListing;
import com.aliyun.oss.model.ObjectMetadata;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Date;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;

/**
 * Aliyun OSS implementation of {@link BackupOffsiteStore}.
 *
 * <p>Backup files are already gzip-compressed and AES-GCM encrypted locally
 * before upload; this class only stores the resulting opaque objects under a
 * dedicated prefix. The bucket is expected to be private.
 */
public class OssBackupOffsiteStore implements BackupOffsiteStore, DisposableBean {

    private static final Logger log = LoggerFactory.getLogger(OssBackupOffsiteStore.class);
    private static final String BACKUP_NAME_PREFIX = "offerdesk-";
    private static final String SUFFIX_PLAIN = ".sql.gz";
    private static final String SUFFIX_ENCRYPTED = ".sql.gz.enc";

    private final OSS client;
    private final String bucket;
    private final String prefix;
    private final boolean ownsClient;

    public OssBackupOffsiteStore(OSS client, String bucket, String prefix) {
        this(client, bucket, prefix, false);
    }

    public OssBackupOffsiteStore(OSS client, String bucket, String prefix, boolean ownsClient) {
        if (client == null) {
            throw new IllegalArgumentException("OSS 客户端不能为空");
        }
        if (bucket == null || bucket.isBlank()) {
            throw new IllegalArgumentException("异地备份 OSS bucket 不能为空");
        }
        this.client = client;
        this.bucket = bucket.trim();
        this.prefix = normalizePrefix(prefix);
        this.ownsClient = ownsClient;
    }

    @Override
    public boolean enabled() {
        return true;
    }

    @Override
    public void upload(Path file, String fileName) {
        String objectKey = objectKey(fileName);
        try (InputStream input = Files.newInputStream(file)) {
            ObjectMetadata metadata = new ObjectMetadata();
            metadata.setContentLength(Files.size(file));
            metadata.setContentType("application/octet-stream");
            client.putObject(bucket, objectKey, input, metadata);
        } catch (Exception ex) {
            throw new IllegalStateException("OSS 备份上传失败: " + objectKey
                    + (ex.getMessage() == null ? "" : " (" + ex.getMessage() + ")"), ex);
        }
    }

    @Override
    public int cleanupExpired(int retentionDays) {
        Instant cutoff = Instant.now().minusSeconds(Math.max(1, retentionDays) * 86400L);
        int deleted = 0;
        try {
            String marker = null;
            do {
                ListObjectsRequest request = new ListObjectsRequest(bucket)
                        .withPrefix(prefix)
                        .withMaxKeys(1000);
                if (marker != null && !marker.isEmpty()) {
                    request.setMarker(marker);
                }
                ObjectListing listing = client.listObjects(request);
                for (OSSObjectSummary summary : listing.getObjectSummaries()) {
                    if (!isBackupObject(summary.getKey())) {
                        continue;
                    }
                    Date lastModified = summary.getLastModified();
                    if (lastModified != null && lastModified.toInstant().isBefore(cutoff)) {
                        client.deleteObject(bucket, summary.getKey());
                        deleted++;
                    }
                }
                marker = listing.getNextMarker();
                if (!listing.isTruncated()) {
                    break;
                }
            } while (marker != null && !marker.isEmpty());
        } catch (Exception ex) {
            throw new IllegalStateException("OSS 过期备份清理失败: "
                    + (ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage()), ex);
        }
        if (deleted > 0) {
            log.info("offsite backup cleanup: deleted={}, retentionDays={}", deleted, retentionDays);
        }
        return deleted;
    }

    @Override
    public void destroy() {
        if (ownsClient) {
            try {
                client.shutdown();
            } catch (Exception ex) {
                log.warn("shutdown backup OSS client failed: {}", ex.getMessage());
            }
        }
    }

    private boolean isBackupObject(String key) {
        if (key == null || !key.startsWith(prefix)) {
            return false;
        }
        String name = key.substring(prefix.length());
        if (name.isEmpty() || name.contains("/")) {
            return false;
        }
        return name.startsWith(BACKUP_NAME_PREFIX)
                && (name.endsWith(SUFFIX_PLAIN) || name.endsWith(SUFFIX_ENCRYPTED));
    }

    private String objectKey(String fileName) {
        if (fileName == null || fileName.isBlank()
                || !fileName.matches("[A-Za-z0-9._-]+")) {
            throw new IllegalArgumentException("非法备份文件名: " + fileName);
        }
        return prefix + fileName;
    }

    private static String normalizePrefix(String value) {
        if (value == null || value.isBlank()) {
            return "backups/";
        }
        String normalized = value.trim();
        while (normalized.startsWith("/")) {
            normalized = normalized.substring(1);
        }
        if (normalized.contains("..")) {
            throw new IllegalArgumentException("异地备份前缀非法: " + value);
        }
        return normalized.isEmpty() || normalized.endsWith("/") ? normalized : normalized + "/";
    }
}
