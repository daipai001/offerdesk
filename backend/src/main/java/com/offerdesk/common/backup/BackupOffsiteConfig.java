package com.offerdesk.common.backup;

import com.aliyun.oss.OSS;
import com.aliyun.oss.OSSClientBuilder;
import com.offerdesk.common.storage.StorageProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Builds the offsite backup store. Disabled by default so local deployments
 * keep working without OSS credentials.
 */
@Configuration
@EnableConfigurationProperties(BackupOffsiteProperties.class)
public class BackupOffsiteConfig {

    private static final Logger log = LoggerFactory.getLogger(BackupOffsiteConfig.class);

    @Bean
    public BackupOffsiteStore backupOffsiteStore(BackupOffsiteProperties properties,
            StorageProperties storageProperties) {
        if (!properties.isEnabled()) {
            return BackupOffsiteStore.disabled();
        }
        String type = properties.getType() == null || properties.getType().isBlank()
                ? "oss" : properties.getType().trim();
        if (!"oss".equalsIgnoreCase(type)) {
            throw new IllegalStateException("BACKUP_OFFSITE_TYPE 仅支持 oss，当前值: " + type);
        }
        StorageProperties.Oss fallback = storageProperties.getOss();
        String endpoint = resolve(properties.getEndpoint(), fallback.getEndpoint(),
                "BACKUP_OFFSITE_ENDPOINT");
        String bucket = resolve(properties.getBucket(), fallback.getBucket(),
                "BACKUP_OFFSITE_BUCKET");
        String accessKeyId = resolve(properties.getAccessKeyId(), fallback.getAccessKeyId(),
                "BACKUP_OFFSITE_ACCESS_KEY_ID");
        String accessKeySecret = resolve(properties.getAccessKeySecret(),
                fallback.getAccessKeySecret(), "BACKUP_OFFSITE_ACCESS_KEY_SECRET");
        OSS client = new OSSClientBuilder().build(endpoint, accessKeyId, accessKeySecret);
        OssBackupOffsiteStore store = new OssBackupOffsiteStore(client, bucket,
                properties.getPrefix(), true);
        log.info("offsite database backup enabled: type=oss, bucket={}, prefix={}",
                bucket, properties.getPrefix());
        return store;
    }

    private String resolve(String value, String fallback, String name) {
        if (value != null && !value.isBlank()) {
            return value.trim();
        }
        if (fallback != null && !fallback.isBlank()) {
            return fallback.trim();
        }
        throw new IllegalStateException("开启异地备份时 " + name
                + " 不能为空（或配置对应的 OSS_* 变量复用现有 OSS 设置）");
    }
}
