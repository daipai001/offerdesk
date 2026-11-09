package com.offerdesk.common.storage;

import com.aliyun.oss.OSS;
import com.aliyun.oss.model.CannedAccessControlList;
import com.aliyun.oss.model.ListObjectsRequest;
import com.aliyun.oss.model.OSSObject;
import com.aliyun.oss.model.OSSObjectSummary;
import com.aliyun.oss.model.ObjectListing;
import com.aliyun.oss.model.ObjectMetadata;
import java.io.InputStream;
import org.springframework.core.io.InputStreamResource;
import org.springframework.core.io.Resource;

/** 阿里云 OSS 存储。 */
public class OssFileStorage implements FileStorage {

    private final OSS client;
    private final String bucket;
    private final String prefix;
    private final String publicUrlBase;
    private final boolean publicRead;

    public OssFileStorage(OSS client, String bucket, String prefix,
            String publicUrlBase, boolean publicRead) {
        if (client == null) {
            throw new StorageException("OSS 客户端未初始化");
        }
        if (bucket == null || bucket.isBlank()) {
            throw new StorageException("OSS_BUCKET 不能为空");
        }
        this.client = client;
        this.bucket = bucket.trim();
        this.prefix = normalizeKeyPrefix(prefix);
        this.publicUrlBase = normalizeUrlBase(publicUrlBase);
        this.publicRead = publicRead;
    }

    @Override
    public String put(String key, InputStream input, long size, String contentType) {
        String objectKey = objectKey(key);
        ObjectMetadata metadata = new ObjectMetadata();
        metadata.setContentLength(size);
        if (contentType != null && !contentType.isBlank()) {
            metadata.setContentType(contentType);
        }
        if (publicRead) {
            metadata.setObjectAcl(CannedAccessControlList.PublicRead);
        }
        try {
            client.putObject(bucket, objectKey, input, metadata);
        } catch (Exception ex) {
            throw new StorageException("OSS 上传失败: " + objectKey, ex);
        }
        return url(key);
    }

    @Override
    public InputStream open(String key) {
        try {
            OSSObject object = client.getObject(bucket, objectKey(key));
            return object.getObjectContent();
        } catch (Exception ex) {
            throw new StorageException("OSS 读取失败: " + objectKey(key), ex);
        }
    }

    @Override
    public Resource resource(String key) {
        return new InputStreamResource(open(key));
    }

    @Override
    public long size(String key) {
        try {
            return client.getObjectMetadata(bucket, objectKey(key)).getContentLength();
        } catch (Exception ex) {
            throw new StorageException("OSS 对象大小读取失败: " + objectKey(key), ex);
        }
    }

    @Override
    public boolean exists(String key) {
        try {
            return client.doesObjectExist(bucket, objectKey(key));
        } catch (Exception ex) {
            throw new StorageException("OSS 对象检查失败: " + objectKey(key), ex);
        }
    }

    @Override
    public void delete(String key) {
        try {
            client.deleteObject(bucket, objectKey(key));
        } catch (Exception ex) {
            throw new StorageException("OSS 删除失败: " + objectKey(key), ex);
        }
    }

    @Override
    public void deletePrefix(String prefix) {
        String objectPrefix = objectKey(prefix);
        try {
            String marker = null;
            do {
                ListObjectsRequest request = new ListObjectsRequest(bucket)
                        .withPrefix(objectPrefix)
                        .withMaxKeys(1000);
                if (marker != null && !marker.isEmpty()) {
                    request.setMarker(marker);
                }
                ObjectListing listing = client.listObjects(request);
                for (OSSObjectSummary summary : listing.getObjectSummaries()) {
                    client.deleteObject(bucket, summary.getKey());
                }
                marker = listing.getNextMarker();
                if (!listing.isTruncated()) {
                    break;
                }
            } while (marker != null && !marker.isEmpty());
        } catch (Exception ex) {
            throw new StorageException("OSS 前缀删除失败: " + objectPrefix, ex);
        }
    }

    @Override
    public String url(String key) {
        if (publicUrlBase == null) {
            return key;
        }
        return publicUrlBase + "/" + objectKey(key);
    }

    @Override
    public String keyFromUrl(String url) {
        if (url == null || publicUrlBase == null) {
            return null;
        }
        String base = publicUrlBase + "/";
        String value = url.trim();
        int query = value.indexOf('?');
        if (query >= 0) {
            value = value.substring(0, query);
        }
        if (!value.startsWith(base)) {
            return null;
        }
        String objectKey = value.substring(base.length());
        if (!objectKey.startsWith(prefix)) {
            return null;
        }
        String key = objectKey.substring(prefix.length());
        return key.isBlank() ? null : key;
    }

    @Override
    public boolean remote() {
        return true;
    }

    private String objectKey(String key) {
        if (key == null || key.isBlank()) {
            throw new StorageException("存储 key 不能为空");
        }
        String cleaned = key.startsWith("/") ? key.substring(1) : key;
        if (cleaned.contains("..")) {
            throw new StorageException("非法存储 key: " + key);
        }
        return prefix + cleaned;
    }

    private static String normalizeKeyPrefix(String value) {
        if (value == null || value.isBlank()) {
            return "";
        }
        String prefix = value.trim();
        while (prefix.startsWith("/")) {
            prefix = prefix.substring(1);
        }
        return prefix.isEmpty() || prefix.endsWith("/") ? prefix : prefix + "/";
    }

    private static String normalizeUrlBase(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String base = value.trim();
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        return base;
    }
}
