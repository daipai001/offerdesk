package com.offerdesk.module.user.job.support;

import com.fasterxml.jackson.databind.JsonNode;
import com.offerdesk.common.dictionary.ReloadableJson;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 岗位族别名表：优先从 {@code DICTIONARY_DIR/job-family-aliases.json} 加载，
 * 30 秒缓存；外部文件不存在时回退 classpath {@code resources/data/job-family-aliases.json}。
 *
 * <p>数组顺序即匹配优先级，命中第一个即返回。<b>顺序必须稳定</b>：
 * 原实现用 {@code Map.of} 保存同样的数据，而不可变 Map 的遍历顺序由 JVM 启动时
 * 随机生成的 SALT 决定，「产品运营」这类同时能命中「产品」和「运营」的标题，
 * 在不同进程里会归到不同岗位族。改成有序数组后结果固定。</p>
 *
 * <p>这张表是内置兜底；运营发布的 {@code job_family_rules} 优先覆盖它。</p>
 */
public final class JobFamilyCatalog {

    private static final long TTL_MILLIS = 30_000L;

    private static volatile Snapshot snapshot;
    private static volatile long loadedAt;

    private JobFamilyCatalog() {
    }

    public static List<Family> families() {
        return current().families();
    }

    /** 按枚举 code 取族定义，找不到返回 null。 */
    public static Family byCode(String code) {
        return code == null ? null : current().byCode().get(code.trim().toUpperCase(Locale.ROOT));
    }

    /** 自由文本按顺序匹配别名，返回第一个命中的族 code；无命中返回 null。 */
    public static String resolve(String lowercasedText) {
        if (lowercasedText == null || lowercasedText.isEmpty()) {
            return null;
        }
        for (Family family : current().families()) {
            for (String alias : family.aliases()) {
                if (containsAlias(lowercasedText, alias)) {
                    return family.code();
                }
            }
        }
        return null;
    }

    /**
     * 中文别名按子串匹配；英文/数字别名要求左右不是 ASCII 字母或数字，
     * 避免「ai」命中「maintain」、「ui」命中「build」、「ios」命中「scenarios」。
     */
    private static boolean containsAlias(String text, String alias) {
        if (alias == null || alias.isEmpty()) {
            return false;
        }
        int index = text.indexOf(alias);
        while (index >= 0) {
            if (!isAsciiAlias(alias) || hasAsciiBoundary(text, index, alias.length())) {
                return true;
            }
            index = text.indexOf(alias, index + 1);
        }
        return false;
    }

    private static boolean hasAsciiBoundary(String text, int index, int length) {
        boolean leftOk = index == 0 || !isAsciiWord(text.charAt(index - 1));
        int end = index + length;
        boolean rightOk = end >= text.length() || !isAsciiWord(text.charAt(end));
        return leftOk && rightOk;
    }

    private static boolean isAsciiAlias(String alias) {
        for (int i = 0; i < alias.length(); i++) {
            if (alias.charAt(i) > 127) {
                return false;
            }
        }
        return true;
    }

    private static boolean isAsciiWord(char value) {
        return (value >= 'a' && value <= 'z') || (value >= '0' && value <= '9');
    }

    private static Snapshot current() {
        long now = System.currentTimeMillis();
        Snapshot cached = snapshot;
        if (cached != null && now - loadedAt < TTL_MILLIS) {
            return cached;
        }
        synchronized (JobFamilyCatalog.class) {
            if (snapshot != null && now - loadedAt < TTL_MILLIS) {
                return snapshot;
            }
            snapshot = load();
            loadedAt = now;
            return snapshot;
        }
    }

    private static Snapshot load() {
        JsonNode root = ReloadableJson.read("job-family-aliases.json",
                "/data/job-family-aliases.json");
        List<Family> loaded = new ArrayList<>();
        for (JsonNode node : root.path("families")) {
            String code = node.path("code").asText("");
            String name = node.path("name").asText("");
            List<String> aliases = new ArrayList<>();
            for (JsonNode alias : node.path("aliases")) {
                String value = alias.asText("");
                if (!value.isEmpty()) {
                    aliases.add(value.toLowerCase(Locale.ROOT));
                }
            }
            if (code.isEmpty() || aliases.isEmpty()) {
                continue;
            }
            loaded.add(new Family(code, name, List.copyOf(aliases)));
        }
        if (loaded.isEmpty()) {
            throw new IllegalStateException("岗位族别名表为空");
        }
        return new Snapshot(List.copyOf(loaded), indexByCode(loaded));
    }

    private static Map<String, Family> indexByCode(List<Family> families) {
        Map<String, Family> index = new LinkedHashMap<>();
        for (Family family : families) {
            index.put(family.code(), family);
        }
        return Map.copyOf(index);
    }

    /** 一个岗位族：枚举 code、中文名、别名列表（已转小写）。 */
    public record Family(String code, String name, List<String> aliases) {
    }

    private record Snapshot(List<Family> families, Map<String, Family> byCode) {
    }
}
