package com.offerdesk.common.dictionary;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * 文本匹配用的关键词表，统一从 {@code resources/data/keywords.json} 加载。
 *
 * <p>原先这三份词表分散在 {@code JobParseService} 与 {@code ResumeOptimizationServiceImpl}
 * 的常量里，改一个词要动 Java。现在集中到数据文件，改词只需换 JSON。
 *
 * <p><b>大小写必须原样保留</b>：{@code techKeywords} 与 {@code skillKeywords} 的调用方
 * 没有统一转小写（{@code containsAny(text, ...)} 直接匹配原文），所以 "Java"、"iOS"
 * 这类首字母大写的词是有效条目，转成小写会让它们永远匹配不上。
 *
 * <p>三份词表语义不同，不要合并成一个：
 * <ul>
 *   <li>{@code skillWords}：简历里的技能词，调用方已把文本转小写，所以全部小写；</li>
 *   <li>{@code techKeywords}：判断文本像不像技术岗；</li>
 *   <li>{@code skillKeywords}：判断一条要求是不是技能型要求。</li>
 * </ul>
 */
public final class KeywordDictionary {

    private static final String RESOURCE = "/data/keywords.json";

    private static final List<String> SKILL_WORDS;
    private static final List<String> TECH_KEYWORDS;
    private static final List<String> SKILL_KEYWORDS;

    static {
        JsonNode root = load();
        SKILL_WORDS = read(root, "skillWords");
        TECH_KEYWORDS = read(root, "techKeywords");
        SKILL_KEYWORDS = read(root, "skillKeywords");
    }

    private KeywordDictionary() {
    }

    private static JsonNode load() {
        try (InputStream in = KeywordDictionary.class.getResourceAsStream(RESOURCE)) {
            if (in == null) {
                throw new IllegalStateException("classpath 缺少 " + RESOURCE);
            }
            return new ObjectMapper().readTree(in);
        } catch (IOException ex) {
            throw new IllegalStateException("加载关键词表失败", ex);
        }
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

    /** 简历技能词，全部小写。 */
    public static List<String> skillWords() {
        return SKILL_WORDS;
    }

    /** 技术岗判断词，保留原始大小写。 */
    public static List<String> techKeywords() {
        return TECH_KEYWORDS;
    }

    /** 技能型要求判断词，保留原始大小写。 */
    public static List<String> skillKeywords() {
        return SKILL_KEYWORDS;
    }
}
