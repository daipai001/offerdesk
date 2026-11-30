package com.offerdesk.common.dictionary;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 可热更新的 JSON 词典加载器。
 *
 * <p>优先读取 {@code DICTIONARY_DIR}/{fileName}，不存在时回退 classpath。
 * Docker 部署把源码里的 {@code backend/src/main/resources/data} 挂载到
 * {@code /app/dictionaries}，运营改完 JSON 后由各词典的 30 秒缓存自动生效，
 * 不需要重新构建镜像。外部文件损坏时回退 classpath，不影响启动。</p>
 */
public final class ReloadableJson {

    private static final Logger log = LoggerFactory.getLogger(ReloadableJson.class);
    private static final String DIR_PROPERTY = "offerdesk.dictionary.dir";
    private static final String DIR_ENV = "DICTIONARY_DIR";
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private ReloadableJson() {
    }

    public static JsonNode read(String fileName, String classpathResource) {
        Path external = externalPath(fileName);
        if (external != null) {
            try {
                return MAPPER.readTree(Files.readAllBytes(external));
            } catch (IOException ex) {
                log.warn("read external dictionary {} failed, fallback to classpath: {}",
                        external, ex.getMessage());
            }
        }
        try (InputStream input = ReloadableJson.class.getResourceAsStream(classpathResource)) {
            if (input == null) {
                throw new IllegalStateException("classpath 缺少 " + classpathResource);
            }
            return MAPPER.readTree(input);
        } catch (IOException ex) {
            throw new IllegalStateException("加载词典失败：" + classpathResource, ex);
        }
    }

    private static Path externalPath(String fileName) {
        String dir = System.getProperty(DIR_PROPERTY);
        if (dir == null || dir.isBlank()) {
            dir = System.getenv(DIR_ENV);
        }
        if (dir == null || dir.isBlank()) {
            return null;
        }
        Path path = Path.of(dir, fileName);
        return Files.isRegularFile(path) ? path : null;
    }
}
