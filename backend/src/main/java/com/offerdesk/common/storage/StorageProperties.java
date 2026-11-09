package com.offerdesk.common.storage;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** 文件存储配置，对应 application.yml 的 offerdesk.storage。 */
@ConfigurationProperties(prefix = "offerdesk.storage")
public class StorageProperties {

    /** local / oss，默认本地磁盘。 */
    private String type = "local";
    private String avatarDir = "./data/avatars";
    private String exportDir = "./data/exports";
    private String resumeDir = "./data/resumes";
    private String cleanupCron = "0 30 * * * *";
    private final Oss oss = new Oss();

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public String getAvatarDir() {
        return avatarDir;
    }

    public void setAvatarDir(String avatarDir) {
        this.avatarDir = avatarDir;
    }

    public String getExportDir() {
        return exportDir;
    }

    public void setExportDir(String exportDir) {
        this.exportDir = exportDir;
    }

    public String getResumeDir() {
        return resumeDir;
    }

    public void setResumeDir(String resumeDir) {
        this.resumeDir = resumeDir;
    }

    public String getCleanupCron() {
        return cleanupCron;
    }

    public void setCleanupCron(String cleanupCron) {
        this.cleanupCron = cleanupCron;
    }

    public Oss getOss() {
        return oss;
    }

    public static class Oss {

        private String endpoint;
        private String bucket;
        private String accessKeyId;
        private String accessKeySecret;
        /** 头像公开访问域名/CDN，留空则用 bucket.endpoint 拼默认域名。 */
        private String publicBaseUrl;
        private String avatarPrefix = "avatars/";
        private String resumePrefix = "resumes/";
        private String exportPrefix = "exports/";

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

        public String getPublicBaseUrl() {
            return publicBaseUrl;
        }

        public void setPublicBaseUrl(String publicBaseUrl) {
            this.publicBaseUrl = publicBaseUrl;
        }

        public String getAvatarPrefix() {
            return avatarPrefix;
        }

        public void setAvatarPrefix(String avatarPrefix) {
            this.avatarPrefix = avatarPrefix;
        }

        public String getResumePrefix() {
            return resumePrefix;
        }

        public void setResumePrefix(String resumePrefix) {
            this.resumePrefix = resumePrefix;
        }

        public String getExportPrefix() {
            return exportPrefix;
        }

        public void setExportPrefix(String exportPrefix) {
            this.exportPrefix = exportPrefix;
        }
    }
}
