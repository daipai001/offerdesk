package com.offerdesk.common.dictionary;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;

/**
 * 文本匹配用的关键词表，优先从 {@code DICTIONARY_DIR/keywords.json} 加载，
 * 30 秒缓存；外部文件不存在时回退 classpath {@code resources/data/keywords.json}。
 *
 * <p><b>大小写必须原样保留</b>：{@code techKeywords} 与 {@code skillKeywords} 的调用方
 * 没有统一转小写（{@code containsAny(text, ...)} 直接匹配原文），所以 "Java"、"iOS"
 * 这类首字母大写的词是有效条目，转成小写会让它们永远匹配不上。</p>
 *
 * <p>三份词表语义不同，不要合并成一个：
 * <ul>
 *   <li>{@code skillWords}：简历里的技能词，调用方已把文本转小写，所以全部小写；</li>
 *   <li>{@code techKeywords}：判断文本像不像技术岗；</li>
 *   <li>{@code skillKeywords}：判断一条要求是不是技能型要求。</li>
 * </ul>
 */
public final class KeywordDictionary {

    private static final long TTL_MILLIS = 30_000L;

    private static volatile Snapshot snapshot;
    private static volatile long loadedAt;

    private KeywordDictionary() {
    }

    /** 简历技能词，全部小写。 */
    public static List<String> skillWords() {
        return current().skillWords();
    }

    /** 技术岗判断词，保留原始大小写。 */
    public static List<String> techKeywords() {
        return current().techKeywords();
    }

    /** 技能型要求判断词，保留原始大小写。 */
    public static List<String> skillKeywords() {
        return current().skillKeywords();
    }

    private static Snapshot current() {
        long now = System.currentTimeMillis();
        Snapshot cached = snapshot;
        if (cached != null && now - loadedAt < TTL_MILLIS) {
            return cached;
        }
        synchronized (KeywordDictionary.class) {
            if (snapshot != null && now - loadedAt < TTL_MILLIS) {
                return snapshot;
            }
            snapshot = load();
            loadedAt = now;
            return snapshot;
        }
    }

    private static Snapshot load() {
        JsonNode root = ReloadableJson.read("keywords.json", "/data/keywords.json");
        return new Snapshot(read(root, "skillWords"), read(root, "techKeywords"),
                read(root, "skillKeywords"));
    }

    private static List<String> read(JsonNode root, String field) {
        JsonNode node = root.path(field);
        if (!node.isArray() || node.isEmpty()) {
            throw new IllegalStateException("关键词表缺少段落或为空：" + field);
        }
        List<String> values = new ArrayList<>();
        for (JsonNode item : node) {
            values.add(item.asText());
        }
        return List.copyOf(values);
    }

    private record Snapshot(List<String> skillWords, List<String> techKeywords,
            List<String> skillKeywords) {
    }
}
