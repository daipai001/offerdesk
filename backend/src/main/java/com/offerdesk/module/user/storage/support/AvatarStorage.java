package com.offerdesk.module.user.storage.support;

import com.offerdesk.common.api.BizException;
import com.offerdesk.common.api.ErrorCode;
import com.offerdesk.common.storage.FileStorage;
import com.offerdesk.common.storage.LocalFileStorage;
import com.offerdesk.common.storage.StorageException;
import jakarta.annotation.PostConstruct;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;
import com.offerdesk.module.user.config.WebConfig;

/**
 * 头像文件存储。默认落本地 avatar-dir；STORAGE_TYPE=oss 时落阿里云 OSS。
 * 数据库只保存存储实现返回的 URL（本地是 /media/avatars/...，OSS 是完整 HTTPS 地址）。
 */
@Component
public class AvatarStorage {

    private static final Logger log = LoggerFactory.getLogger(AvatarStorage.class);
    private static final String LEGACY_URL_PREFIX = "/media/avatars/";
    private static final long MAX_BYTES = 5L * 1024 * 1024;
    private static final Set<String> ALLOWED_TYPES = Set.of("image/jpeg", "image/png", "image/webp");
    private static final Set<String> ALLOWED_EXTENSIONS = Set.of("jpg", "jpeg", "png", "webp");

    private final FileStorage storage;
    private final LocalFileStorage legacyLocal;
    private final Path root;

    public AvatarStorage(@Qualifier("avatarFileStorage") FileStorage storage,
            @Value("${offerdesk.storage.avatar-dir:./data/avatars}") String avatarDir) {
        this.storage = storage;
        this.root = Paths.get(avatarDir).toAbsolutePath().normalize();
        // OSS 模式下仍保留本地根目录：旧头像可能还是 /media/avatars/...，
        // 换头像/注销时需要把历史本地文件一起删掉。
        this.legacyLocal = storage.remote()
                ? new LocalFileStorage(avatarDir, LEGACY_URL_PREFIX)
                : null;
    }

    @PostConstruct
    void init() throws IOException {
        Files.createDirectories(root);
    }

    /** 头像根目录，WebConfig 用它注册 /media/avatars/** 静态资源映射。 */
    public Path root() {
        return root;
    }

    /**
     * 保存头像：校验大小与类型，文件名使用“用户 ID + 随机串”，
     * 返回可直接拼到域名后的相对路径或 OSS 完整 URL。
     */
    public String save(long userId, MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BizException(ErrorCode.INVALID_PARAM, "请选择头像文件");
        }
        if (file.getSize() > MAX_BYTES) {
            throw new BizException(ErrorCode.FILE_TOO_LARGE);
        }

        String contentType = file.getContentType() == null ? "" : file.getContentType().toLowerCase(Locale.ROOT);
        String extension = extensionOf(file.getOriginalFilename());
        if (!ALLOWED_TYPES.contains(contentType)) {
            if (!"application/octet-stream".equals(contentType) || !ALLOWED_EXTENSIONS.contains(extension)) {
                throw new BizException(ErrorCode.FILE_TYPE_UNSUPPORTED, "头像仅支持 JPG / PNG / WebP");
            }
        }
        if (extension.isEmpty()) {
            extension = switch (contentType) {
                case "image/png" -> "png";
                case "image/webp" -> "webp";
                default -> "jpg";
            };
        }

        String filename = userId + "-" + UUID.randomUUID().toString().replace("-", "") + "." + extension;
        try (InputStream input = file.getInputStream()) {
            return storage.put(filename, input, file.getSize(), contentTypeOf(extension));
        } catch (IOException ex) {
            log.error("read avatar failed, user_id={}", userId, ex);
            throw new BizException(ErrorCode.INTERNAL_ERROR, "头像保存失败，请重试");
        } catch (StorageException ex) {
            log.error("save avatar failed, user_id={}", userId, ex);
            throw new BizException(ErrorCode.INTERNAL_ERROR, "头像保存失败，请重试");
        }
    }

    /**
     * 只允许删除本服务管理的头像，避免路径穿越。
     * OSS 模式下会兼容删除历史本地头像。
     */
    public void delete(String avatarUrl) {
        if (avatarUrl == null || avatarUrl.isBlank()) {
            return;
        }
        String key = storage.keyFromUrl(avatarUrl);
        if (key != null) {
            deleteManaged(storage, key, avatarUrl);
            return;
        }
        if (legacyLocal != null) {
            String legacyKey = legacyLocal.keyFromUrl(avatarUrl);
            if (legacyKey != null) {
                deleteManaged(legacyLocal, legacyKey, avatarUrl);
            }
        }
    }

    /**
     * 注销账号时删除该用户所有历史头像，文件名统一以 userId- 开头。
     * 失败时抛出 StorageException，由文件清理 outbox 重试；不能静默吞掉。
     */
    public void deleteAllForUser(long userId) {
        String prefix = userId + "-";
        StorageException failure = null;
        try {
            storage.deletePrefix(prefix);
        } catch (StorageException ex) {
            failure = ex;
        }
        if (legacyLocal != null) {
            try {
                legacyLocal.deletePrefix(prefix);
            } catch (StorageException ex) {
                if (failure == null) {
                    failure = ex;
                } else {
                    failure.addSuppressed(ex);
                }
            }
        }
        if (failure != null) {
            throw failure;
        }
    }

    private void deleteManaged(FileStorage target, String key, String avatarUrl) {
        if (key.isBlank() || key.contains("/") || key.contains("\\") || key.contains("..")) {
            return;
        }
        try {
            target.delete(key);
        } catch (StorageException ex) {
            log.warn("delete avatar {} failed: {}", avatarUrl, ex.getMessage());
        }
    }

    private String contentTypeOf(String extension) {
        return switch (extension) {
            case "png" -> "image/png";
            case "webp" -> "image/webp";
            default -> "image/jpeg";
        };
    }

    private String extensionOf(String filename) {
        if (filename == null) {
            return "";
        }
        int dot = filename.lastIndexOf('.');
        if (dot < 0 || dot == filename.length() - 1) {
            return "";
        }
        String extension = filename.substring(dot + 1).toLowerCase(Locale.ROOT);
        return ALLOWED_EXTENSIONS.contains(extension) ? extension : "";
    }
}
