package com.offerdesk.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.offerdesk.config.AiProperties;
import com.offerdesk.dto.ResumeImportItem;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * AI 简历抽取：把简历正文结构化成「项目 / 实习 / 技能 / 奖项」四类能力条目。
 *
 * <p>只做抽取和归类，不评分、不补写原文没有的经历。
 * 未配置、超时、输出非法或没有有效条目时抛 {@link AiUnavailableException}，
 * 由 {@link ResumeImportService} 回退到规则解析，保证导入流程始终可用。</p>
 */
@Service
public class AiResumeParseService {

    private static final Logger log = LoggerFactory.getLogger(AiResumeParseService.class);
    private static final int MAX_RESUME_CHARS = 12000;
    private static final int MAX_ITEMS = 20;
    private static final int MAX_TITLE = 40;
    private static final int MAX_CONTENT = 500;
    private static final int MAX_TAGS = 10;
    private static final int MIN_RESUME_TOKENS = 3000;
    private static final Set<String> CATEGORIES = Set.of("PROJECT", "INTERNSHIP", "SKILL", "AWARD");

    private static final String SYSTEM_PROMPT = """
            你是简历结构化解析器，只输出一个 JSON 对象，不要 markdown、不要解释。
            JSON 结构：
            {"items":[{"category":"PROJECT|INTERNSHIP|SKILL|AWARD","title":string,
                       "content":string,"metrics":string|null,"tags":string[]}]}
            分类规则：
            1. PROJECT：项目经历。标题写项目名称；content 写候选人负责的模块、技术方案和最终结果。
            2. INTERNSHIP：实习/工作经历。标题写「公司 · 岗位」；content 写负责模块、协作方式和交付结果。
            3. SKILL：技能。标题写「技能清单」；content 汇总技能，tags 写技术关键词。
            4. AWARD：竞赛、奖学金、荣誉。标题写奖项名称；content 写级别、名次和时间。
            其他要求：
            - 只依据原文，不编造；姓名、性别、电话、邮箱、求职意向、教育起止时间不要作为条目。
            - 同一段经历只输出一条，不要把「职责」「项目简介」「技术栈」拆成多条。
            - 标题不超过 40 字，content 不超过 500 字，tags 最多 10 个。
            - 最多输出 20 条；没有对应内容时 items 返回空数组。
            """;

    private final AiClient aiClient;
    private final AiProperties properties;

    public AiResumeParseService(AiClient aiClient, AiProperties properties) {
        this.aiClient = aiClient;
        this.properties = properties;
    }

    /** AI 是否可用；不可用时调用方直接走规则解析。 */
    public boolean available() {
        return aiClient.available();
    }

    /**
     * 调用模型抽取简历条目。输出不合法时抛 AiUnavailableException，不返回半成品。
     */
    public List<ResumeImportItem> parse(String text) {
        if (!available()) {
            throw new AiUnavailableException("AI 未启用或缺少 api-key 配置");
        }
        String content = text == null ? "" : text;
        if (content.length() > MAX_RESUME_CHARS) {
            content = content.substring(0, MAX_RESUME_CHARS);
        }
        String userPrompt = "简历原文（已脱敏）：\n" + content;
        int maxTokens = Math.max(properties.getMaxTokens(), MIN_RESUME_TOKENS);
        JsonNode node = aiClient.readJson(aiClient.complete(SYSTEM_PROMPT, userPrompt, maxTokens));

        JsonNode itemsNode = node.get("items");
        if (itemsNode == null || !itemsNode.isArray()) {
            throw new AiUnavailableException("模型未返回能力条目数组");
        }
        List<ResumeImportItem> items = new ArrayList<>();
        for (JsonNode item : itemsNode) {
            String category = item.path("category").asText("").toUpperCase(Locale.ROOT);
            if (!CATEGORIES.contains(category)) {
                continue;
            }
            String title = clean(item.path("title").asText(""), MAX_TITLE);
            String body = clean(item.path("content").asText(""), MAX_CONTENT);
            if (title == null || body == null) {
                continue;
            }
            String metrics = clean(item.path("metrics").asText(""), 128);
            List<String> tags = cleanTags(item.get("tags"));
            items.add(new ResumeImportItem(category, title, body, metrics, tags));
            if (items.size() >= MAX_ITEMS) {
                break;
            }
        }
        if (items.isEmpty()) {
            throw new AiUnavailableException("模型未返回有效能力条目");
        }
        log.info("ai resume parse ok, items={}", items.size());
        return items;
    }

    private String clean(String value, int maxLength) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String trimmed = value.replaceAll("\\s+", " ").trim();
        return trimmed.length() > maxLength ? trimmed.substring(0, maxLength) : trimmed;
    }

    private List<String> cleanTags(JsonNode node) {
        if (node == null || !node.isArray()) {
            return List.of();
        }
        List<String> tags = new ArrayList<>();
        for (JsonNode tag : node) {
            String value = clean(tag.asText(""), 32);
            if (value == null) {
                continue;
            }
            boolean duplicated = tags.stream().anyMatch(existing -> existing.equalsIgnoreCase(value));
            if (!duplicated) {
                tags.add(value);
            }
            if (tags.size() >= MAX_TAGS) {
                break;
            }
        }
        return tags;
    }
}
