package com.offerdesk.common.backup;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Offsite database backup settings, bound from {@code offerdesk.backup.offsite}.
 *
 * <p>When endpoint/bucket/credentials are blank, {@link BackupOffsiteConfig}
 * falls back to the existing {@code offerdesk.storage.oss} configuration so a
 * deployment that already uses OSS can enable offsite backups with one flag.
 */
@ConfigurationProperties(prefix = "offerdesk.backup.offsite")
public class BackupOffsiteProperties {

    private boolean enabled = false;
    /** Only {@code oss} is supported. */
    private String type = "oss";
    private String endpoint;
    private String bucket;
    private String prefix = "backups/";
    private String accessKeyId;
    private String accessKeySecret;

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public String getEndpoint() {
        return endpoint;
    }

    public void setEndpoint(String endpoint) {
        this.endpoint = endpoint;
    }

    public String getBucket() {
        return bucket;
    }

    public void setBucket(String bucket) {
        this.bucket = bucket;
    }

    public String getPrefix() {
        return prefix;
    }

    public void setPrefix(String prefix) {
        this.prefix = prefix;
    }

    public String getAccessKeyId() {
        return accessKeyId;
    }

    public void setAccessKeyId(String accessKeyId) {
        this.accessKeyId = accessKeyId;
    }

    public String getAccessKeySecret() {
        return accessKeySecret;
    }

    public void setAccessKeySecret(String accessKeySecret) {
        this.accessKeySecret = accessKeySecret;
    }
}
