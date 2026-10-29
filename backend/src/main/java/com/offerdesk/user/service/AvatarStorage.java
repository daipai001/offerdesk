package com.offerdesk.user.service;

import com.offerdesk.common.api.BizException;
import com.offerdesk.common.api.ErrorCode;
import jakarta.annotation.PostConstruct;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

/**
 * 头像文件存储。文件落在本地 avatar-dir，数据库只保存 /media/avatars/... 相对路径。
 */
@Component
public class AvatarStorage {

    private static final Logger log = LoggerFactory.getLogger(AvatarStorage.class);
    private static final String URL_PREFIX = "/media/avatars/";
    private static final long MAX_BYTES = 5L * 1024 * 1024;
    private static final Set<String> ALLOWED_TYPES = Set.of("image/jpeg", "image/png", "image/webp");
    private static final Set<String> ALLOWED_EXTENSIONS = Set.of("jpg", "jpeg", "png", "webp");

    private final Path root;

    public AvatarStorage(@Value("${offerdesk.storage.avatar-dir:./data/avatars}") String avatarDir) {
        this.root = Paths.get(avatarDir).toAbsolutePath().normalize();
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
     * 返回可直接拼到域名后的相对路径。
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
            Files.copy(input, root.resolve(filename), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException ex) {
            log.error("save avatar failed, user_id={}", userId, ex);
            throw new BizException(ErrorCode.INTERNAL_ERROR, "头像保存失败，请重试");
        }
        return URL_PREFIX + filename;
    }

    /**
     * 只允许删除本服务管理的头像，避免路径穿越。
     */
    public void delete(String avatarUrl) {
        if (avatarUrl == null || !avatarUrl.startsWith(URL_PREFIX)) {
            return;
        }
        String filename = avatarUrl.substring(URL_PREFIX.length());
        if (filename.isBlank() || filename.contains("/") || filename.contains("\\") || filename.contains("..")) {
            return;
        }
        try {
            Files.deleteIfExists(root.resolve(filename));
        } catch (IOException ex) {
            log.warn("delete old avatar failed, url={}", avatarUrl, ex);
        }
    }

    /** 注销账号时删除该用户所有历史头像，文件名统一以 userId- 开头。 */
    public void deleteAllForUser(long userId) {
        if (!Files.exists(root)) {
            return;
        }
        String prefix = userId + "-";
        try (Stream<Path> paths = Files.list(root)) {
            paths.filter(path -> path.getFileName().toString().startsWith(prefix))
                    .forEach(path -> {
                        try {
                            Files.deleteIfExists(path);
                        } catch (IOException ex) {
                            log.warn("delete avatar {} failed: {}", path, ex.getMessage());
                        }
                    });
        } catch (IOException ex) {
            log.warn("list avatar dir for user {} failed: {}", userId, ex.getMessage());
        }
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
