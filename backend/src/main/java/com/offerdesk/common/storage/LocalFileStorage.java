package com.offerdesk.common.storage;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;

/** 本地磁盘存储，开发环境默认实现。 */
public class LocalFileStorage implements FileStorage {

    private final Path root;
    private final String publicUrlPrefix;

    public LocalFileStorage(String rootDir, String publicUrlPrefix) {
        this.root = Paths.get(rootDir).toAbsolutePath().normalize();
        this.publicUrlPrefix = normalizeUrlPrefix(publicUrlPrefix);
        try {
            Files.createDirectories(root);
        } catch (IOException ex) {
            throw new StorageException("本地存储目录创建失败: " + root, ex);
        }
    }

    @Override
    public String put(String key, InputStream input, long size, String contentType) {
        Path target = resolve(key);
        try {
            Path parent = target.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Files.copy(input, target, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException ex) {
            throw new StorageException("本地文件写入失败: " + key, ex);
        }
        return url(key);
    }

    @Override
    public InputStream open(String key) {
        try {
            return Files.newInputStream(resolve(key));
        } catch (IOException ex) {
            throw new StorageException("本地文件读取失败: " + key, ex);
        }
    }

    @Override
    public Resource resource(String key) {
        return new FileSystemResource(resolve(key));
    }

    @Override
    public long size(String key) {
        try {
            return Files.size(resolve(key));
        } catch (IOException ex) {
            throw new StorageException("本地文件大小读取失败: " + key, ex);
        }
    }

    @Override
    public boolean exists(String key) {
        return Files.isRegularFile(resolve(key));
    }

    @Override
    public void delete(String key) {
        try {
            Files.deleteIfExists(resolve(key));
        } catch (IOException ex) {
            throw new StorageException("本地文件删除失败: " + key, ex);
        }
    }

    @Override
    public void deletePrefix(String prefix) {
        Path target = resolve(prefix);
        try {
            if (Files.isDirectory(target)) {
                deleteTree(target);
                return;
            }
            if (Files.exists(target)) {
                Files.deleteIfExists(target);
                return;
            }
            // 头像按 userId- 扁平存放，不是目录；在根目录按文件名前缀匹配。
            try (Stream<Path> paths = Files.list(root)) {
                List<Path> matches = paths
                        .filter(path -> path.getFileName().toString().startsWith(prefix))
                        .toList();
                for (Path path : matches) {
                    if (Files.isDirectory(path)) {
                        deleteTree(path);
                    } else {
                        Files.deleteIfExists(path);
                    }
                }
            }
        } catch (IOException ex) {
            throw new StorageException("本地文件前缀删除失败: " + prefix, ex);
        }
    }

    @Override
    public String url(String key) {
        if (publicUrlPrefix == null) {
            return key;
        }
        return publicUrlPrefix + key;
    }

    @Override
    public String keyFromUrl(String url) {
        if (url == null || publicUrlPrefix == null) {
            return null;
        }
        String value = url.trim();
        int query = value.indexOf('?');
        if (query >= 0) {
            value = value.substring(0, query);
        }
        if (!value.startsWith(publicUrlPrefix)) {
            return null;
        }
        String key = value.substring(publicUrlPrefix.length());
        return key.isBlank() ? null : key;
    }

    @Override
    public boolean remote() {
        return false;
    }

    /** 本地根目录，供静态资源映射使用。 */
    public Path root() {
        return root;
    }

    private Path resolve(String key) {
        if (key == null || key.isBlank()) {
            throw new StorageException("存储 key 不能为空");
        }
        Path target = root.resolve(key).normalize();
        if (!target.startsWith(root)) {
            throw new StorageException("非法存储路径: " + key);
        }
        return target;
    }

    private void deleteTree(Path directory) throws IOException {
        try (Stream<Path> paths = Files.walk(directory)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(path);
            }
        }
    }

    private static String normalizeUrlPrefix(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String prefix = value.trim();
        return prefix.endsWith("/") ? prefix : prefix + "/";
    }
}
