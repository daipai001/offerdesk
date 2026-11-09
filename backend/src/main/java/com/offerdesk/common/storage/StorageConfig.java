package com.offerdesk.common.storage;

import com.aliyun.oss.OSS;
import com.aliyun.oss.OSSClientBuilder;
import java.net.URI;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 存储后端装配：本地模式三份根目录，OSS 模式共用同一个客户端、按前缀隔离。
 */
@Configuration
@EnableConfigurationProperties(StorageProperties.class)
public class StorageConfig {

    @Bean(destroyMethod = "shutdown")
    @ConditionalOnProperty(name = "offerdesk.storage.type", havingValue = "oss")
    public OSS ossClient(StorageProperties properties) {
        StorageProperties.Oss oss = properties.getOss();
        return new OSSClientBuilder().build(
                required(oss.getEndpoint(), "OSS_ENDPOINT"),
                required(oss.getAccessKeyId(), "OSS_ACCESS_KEY_ID"),
                required(oss.getAccessKeySecret(), "OSS_ACCESS_KEY_SECRET"));
    }

    @Bean("avatarFileStorage")
    public FileStorage avatarFileStorage(StorageProperties properties, ObjectProvider<OSS> ossClient) {
        return create(properties, properties.getAvatarDir(), properties.getOss().getAvatarPrefix(),
                properties.getOss().getPublicBaseUrl(), "/media/avatars/", true, ossClient);
    }

    @Bean("resumeFileStorage")
    public FileStorage resumeFileStorage(StorageProperties properties, ObjectProvider<OSS> ossClient) {
        return create(properties, properties.getResumeDir(), properties.getOss().getResumePrefix(),
                null, null, false, ossClient);
    }

    @Bean("exportFileStorage")
    public FileStorage exportFileStorage(StorageProperties properties, ObjectProvider<OSS> ossClient) {
        return create(properties, properties.getExportDir(), properties.getOss().getExportPrefix(),
                null, null, false, ossClient);
    }

    private FileStorage create(StorageProperties properties, String localDir, String ossPrefix,
            String configuredPublicBase, String localPublicUrlPrefix, boolean publicRead,
            ObjectProvider<OSS> ossClientProvider) {
        if (!isOss(properties)) {
            return new LocalFileStorage(localDir, localPublicUrlPrefix);
        }
        OSS client = ossClientProvider.getIfAvailable();
        if (client == null) {
            throw new IllegalStateException(
                    "STORAGE_TYPE=oss 但 OSS 客户端未初始化；请确认 STORAGE_TYPE 使用小写 oss");
        }
        String publicBase = configuredPublicBase;
        if (publicRead && (publicBase == null || publicBase.isBlank())) {
            publicBase = defaultPublicBase(properties.getOss().getEndpoint(), properties.getOss().getBucket());
        }
        return new OssFileStorage(client, properties.getOss().getBucket(), ossPrefix, publicBase, publicRead);
    }

    private boolean isOss(StorageProperties properties) {
        String type = properties.getType() == null ? "local" : properties.getType().trim();
        if (type.isEmpty() || "local".equalsIgnoreCase(type)) {
            return false;
        }
        if ("oss".equalsIgnoreCase(type)) {
            return true;
        }
        throw new IllegalStateException("STORAGE_TYPE 仅支持 local 或 oss，当前值: " + type);
    }

    private String defaultPublicBase(String endpoint, String bucket) {
        String value = required(endpoint, "OSS_ENDPOINT");
        required(bucket, "OSS_BUCKET");
        String scheme = "https";
        String host = value;
        if (value.contains("://")) {
            URI uri = URI.create(value);
            scheme = uri.getScheme() == null ? "https" : uri.getScheme();
            host = uri.getHost();
        }
        if (host == null || host.isBlank()) {
            throw new IllegalStateException("OSS_ENDPOINT 格式不正确: " + value);
        }
        return scheme + "://" + bucket.trim() + "." + host;
    }

    private String required(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(name + " 不能为空");
        }
        return value.trim();
    }
}
