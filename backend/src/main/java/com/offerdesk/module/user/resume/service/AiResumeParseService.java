package com.offerdesk.module.user.resume.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.offerdesk.common.ai.AiClient;
import com.offerdesk.common.ai.AiUnavailableException;
import com.offerdesk.common.ai.config.AiProperties;
import com.offerdesk.module.user.resume.domain.dto.ResumeImportItem;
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
    private static final int MAX_RAW_ITEMS = 60;
    private static final int MAX_TITLE = 60;
    private static final int MAX_CONTENT = 1200;
    private static final int MAX_TAGS = 10;
    private static final int MIN_RESUME_TOKENS = 4000;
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
            - 先识别「公司/项目/实习」的边界，再把同一段经历下的职责、项目简介、技术栈、量化结果、迭代记录全部合并到一条 content；绝不能把 bullet、表格行、换行拆成多条。
            - 只有出现新的公司、项目或奖项名称时才新增一条；技术栈、项目简介、职责、成果、亮点、指标、官网地址都不是独立条目。
            - 反例：同一公司下的「项目简介」「技术栈」「官网开发」「耗时降低 35%」必须合并为一条实习经历；同一项目下的「技术栈」「AI 对话引擎」必须合并到该项目条目。
            - 标题写公司/项目/奖项名称，必要时用「公司 · 岗位」；content 可以接近 1200 字，宁可长一点也要保证同一段经历完整。
            - 标题不超过 60 字，content 不超过 1200 字，tags 最多 10 个。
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
    public Result parse(String text) {
        if (!available()) {
            throw new AiUnavailableException("AI 未启用或缺少 api-key 配置");
        }
        String content = text == null ? "" : text;
        if (content.length() > MAX_RESUME_CHARS) {
            content = content.substring(0, MAX_RESUME_CHARS);
        }
        String userPrompt = "简历原文（已脱敏）：\n" + content;
        int maxTokens = Math.max(properties.getMaxTokens(), MIN_RESUME_TOKENS);
        AiClient.AiCompletion completion = aiClient.completeWithUsage(
                SYSTEM_PROMPT, userPrompt, maxTokens);
        JsonNode node = aiClient.readJson(completion.content());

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
            if (items.size() >= MAX_RAW_ITEMS) {
                break;
            }
        }
        if (items.isEmpty()) {
            throw new AiUnavailableException("模型未返回有效能力条目");
        }
        log.info("ai resume parse raw items={}", items.size());
        return new Result(items, completion);
    }

    public String model() {
        return aiClient.model();
    }

    public record Result(List<ResumeImportItem> items, AiClient.AiCompletion usage) {
    }

    /** 供 AI 与规则解析共用：把同一次导入里拆碎的条目合并回完整经历，并控制最终条数。 */
    public List<ResumeImportItem> consolidateForImport(List<ResumeImportItem> items) {
        List<ResumeImportItem> merged = consolidate(items);
        if (merged.size() <= MAX_ITEMS) {
            return merged;
        }
        return new ArrayList<>(merged.subList(0, MAX_ITEMS));
    }

    /**
     * 兜底合并模型拆碎的条目：
     * 1) 丢弃个人信息页眉；
     * 2) 同一分类连续条目中，以公司/项目条目为锚点，把后续「项目简介、技术栈、职责、成果、指标」等片段合并回锚点。
     * 提示词已经要求合并，但模型仍可能按 PDF 行/表格拆条，这里做确定性收敛。
     */
    private List<ResumeImportItem> consolidate(List<ResumeImportItem> items) {
        List<ResumeImportItem> cleaned = new ArrayList<>();
        for (ResumeImportItem item : items) {
            if (!isPersonalInfo(item)) {
                cleaned.add(item);
            }
        }

        // 技能、荣誉先用全局同类合并，避免 PDF 行顺序里夹了别的分类时把同一段内容拆成多张卡。
        List<ResumeImportItem> skills = cleaned.stream()
                .filter(item -> "SKILL".equals(item.category())).toList();
        List<ResumeImportItem> awards = cleaned.stream()
                .filter(item -> "AWARD".equals(item.category())).toList();
        ResumeImportItem mergedSkill = skills.size() > 1
                ? mergeSimpleRun(skills, "SKILL", "技能清单") : null;
        ResumeImportItem mergedAward = awards.size() > 2
                ? mergeSimpleRun(awards, "AWARD", "荣誉与奖项") : null;

        List<ResumeImportItem> compact = new ArrayList<>();
        boolean skillAdded = false;
        boolean awardAdded = false;
        for (ResumeImportItem item : cleaned) {
            if (mergedSkill != null && "SKILL".equals(item.category())) {
                if (!skillAdded) {
                    compact.add(mergedSkill);
                    skillAdded = true;
                }
                continue;
            }
            if (mergedAward != null && "AWARD".equals(item.category())) {
                if (!awardAdded) {
                    compact.add(mergedAward);
                    awardAdded = true;
                }
                continue;
            }
            compact.add(item);
        }

        List<ResumeImportItem> result = new ArrayList<>();
        int index = 0;
        while (index < compact.size()) {
            ResumeImportItem current = compact.get(index);
            String category = current.category();
            boolean experience = "PROJECT".equals(category) || "INTERNSHIP".equals(category);
            if (!experience) {
                result.add(current);
                index++;
                continue;
            }
            int end = index + 1;
            while (end < compact.size() && category.equals(compact.get(end).category())) {
                end++;
            }
            result.addAll(consolidateRun(compact.subList(index, end)));
            index = end;
        }
        return result;
    }

    /** 技能、荣誉这类没有「公司/项目锚点」的同类条目，直接按顺序拼成一张卡。 */
    private ResumeImportItem mergeSimpleRun(List<ResumeImportItem> run, String category, String title) {
        StringBuilder content = new StringBuilder();
        String metrics = null;
        List<String> tags = new ArrayList<>();
        for (ResumeImportItem item : run) {
            if ("SKILL".equals(category)) {
                appendInline(content, item.content());
            } else {
                appendText(content, fragmentText(item));
            }
            metrics = mergeText(metrics, item.metrics());
            mergeTags(tags, item.skillTags());
        }
        return new ResumeImportItem(
                category,
                title,
                clean(content.toString(), MAX_CONTENT),
                metrics,
                tags);
    }

    /** 同一分类的一段连续条目：有公司/项目锚点时，把片段并回最近的锚点。 */
    private List<ResumeImportItem> consolidateRun(List<ResumeImportItem> run) {
        if (run.size() <= 2) {
            return run;
        }
        List<Integer> anchors = new ArrayList<>();
        for (int i = 0; i < run.size(); i++) {
            if (isAnchor(run.get(i))) {
                anchors.add(i);
            }
        }
        if (anchors.isEmpty()) {
            return run;
        }
        List<ResumeImportItem> result = new ArrayList<>();
        for (int i = 0; i < anchors.get(0); i++) {
            result.add(run.get(i));
        }
        for (int i = 0; i < anchors.size(); i++) {
            int start = anchors.get(i);
            int end = i + 1 < anchors.size() ? anchors.get(i + 1) : run.size();
            result.add(mergeGroup(run.subList(start, end)));
        }
        return result;
    }

    private ResumeImportItem mergeGroup(List<ResumeImportItem> group) {
        ResumeImportItem base = group.get(0);
        String title = cleanTitle(base.title());
        String baseContent = normalizeSpace(base.content());
        // 规则解析经常把标题和正文放在同一行，先剥掉正文里重复的标题，
        // 避免合并后出现「广州嘉旭… · 广州嘉旭… 职责」这种重复。
        if (group.size() > 1 && !title.isEmpty() && baseContent.startsWith(title)) {
            baseContent = baseContent.substring(title.length())
                    .replaceFirst("^\\s*(职责|岗位)?\\s*[：:，,；;]?\\s*", "");
        }
        StringBuilder content = new StringBuilder(baseContent);
        String metrics = base.metrics();
        List<String> tags = new ArrayList<>(base.skillTags());
        // 「公司 职责」+「AI 全栈开发工程师」这类组合，把岗位放进标题，正文留给后续片段。
        if (group.size() > 1 && content.length() > 0 && content.length() <= 40 && !title.contains("·")) {
            title = title + " · " + content;
            content = new StringBuilder();
        }
        for (int i = 1; i < group.size(); i++) {
            ResumeImportItem fragment = group.get(i);
            appendText(content, fragmentText(fragment));
            metrics = mergeText(metrics, fragment.metrics());
            mergeTags(tags, fragment.skillTags());
        }
        return new ResumeImportItem(
                base.category(),
                clean(title, MAX_TITLE),
                clean(content.length() == 0 ? base.content() : content.toString(), MAX_CONTENT),
                metrics,
                tags);
    }

    private void mergeTags(List<String> tags, List<String> additions) {
        for (String tag : additions) {
            if (tags.size() >= MAX_TAGS) {
                return;
            }
            boolean duplicated = tags.stream().anyMatch(existing -> existing.equalsIgnoreCase(tag));
            if (!duplicated) {
                tags.add(tag);
            }
        }
    }

    private boolean isAnchor(ResumeImportItem item) {
        String title = normalizeSpace(item.title());
        if (title.isEmpty() || isGenericTitle(title)) {
            return false;
        }
        if ("INTERNSHIP".equals(item.category())) {
            return title.contains("公司") || title.contains("集团") || title.contains("科技")
                    || title.contains("银行") || title.contains("研究院") || title.contains("工作室")
                    || title.endsWith("职责") || title.endsWith("岗位")
                    || (title.contains("·") && item.content() != null && item.content().length() <= 60);
        }
        if ("PROJECT".equals(item.category())) {
            if (startsWithAction(title)) {
                return false;
            }
            return title.contains("平台") || title.contains("系统") || title.contains("小程序")
                    || title.contains("网站") || title.contains("APP") || title.contains("App")
                    || title.endsWith("职责") || title.endsWith("岗位")
                    || (title.contains("·") && item.content() != null && item.content().length() <= 60);
        }
        return false;
    }

    /** 「性能优化与小程序适配」这类是项目下的 bullet，不是新项目，不能当锚点。 */
    private boolean startsWithAction(String title) {
        return title.matches("^(性能优化|体验优化|功能开发|页面开发|接口开发|负责|独立负责|参与|实现|支持|搭建|设计|接入|封装|完成|提升|降低|优化|适配|重构|维护|测试|部署|上线).*");
    }

    private boolean isGenericTitle(String title) {
        String normalized = normalizeSpace(title).replace(" ", "");
        return Set.of("项目简介", "项目介绍", "技术栈", "技术选型", "职责", "工作内容", "主要职责",
                "岗位职责", "成果", "项目成果", "亮点", "项目亮点", "难点", "项目难点",
                "项目线上浏览地址", "线上地址", "项目地址", "在线地址", "个人信息", "联系方式")
                .contains(normalized);
    }

    private boolean isPersonalInfo(ResumeImportItem item) {
        String title = item.title() == null ? "" : item.title();
        String content = item.content() == null ? "" : item.content();
        return title.contains("[手机号已脱敏]") || title.contains("[邮箱已脱敏]")
                || title.matches("^[男女]\\s*[|｜].*")
                || (title.length() <= 20 && content.contains("[手机号已脱敏]"));
    }

    private String cleanTitle(String title) {
        if (title == null) {
            return "";
        }
        return normalizeSpace(title).replaceAll("\\s*(职责|岗位)\\s*$", "").trim();
    }

    /** 片段标题（如「AI 智能对话与推荐引擎」）有信息量时保留在正文里，避免合并后丢标题。 */
    private String fragmentText(ResumeImportItem fragment) {
        String content = normalizeSpace(fragment.content());
        String title = normalizeSpace(fragment.title());
        if (title.isEmpty() || isGenericTitle(title) || content.contains(title)) {
            return content;
        }
        return title + "：" + content;
    }

    private void appendText(StringBuilder target, String text) {
        if (text == null || text.isBlank()) {
            return;
        }
        String value = text.trim();
        if (target.toString().contains(value)) {
            return;
        }
        if (target.length() > 0 && !target.toString().endsWith("；")) {
            target.append("；");
        }
        target.append(value);
    }

    /** 技能清单按 PDF 行拆断时，用空格拼接比「；」更接近原文。 */
    private void appendInline(StringBuilder target, String text) {
        if (text == null || text.isBlank()) {
            return;
        }
        String value = text.trim();
        if (target.toString().contains(value)) {
            return;
        }
        if (target.length() > 0 && !target.toString().endsWith(" ")) {
            target.append(' ');
        }
        target.append(value);
    }

    private String mergeText(String current, String addition) {
        if (addition == null || addition.isBlank()) {
            return current;
        }
        if (current == null || current.isBlank()) {
            return addition;
        }
        return current.contains(addition) ? current : current + "；" + addition;
    }

    private String clean(String value, int maxLength) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String trimmed = normalizeSpace(value);
        return trimmed.length() > maxLength ? trimmed.substring(0, maxLength) : trimmed;
    }

    /** PDF 抽出的全角空格、NBSP、连续空白统一成单个半角空格，避免标题里出现空隙或识别不到锚点。 */
    private String normalizeSpace(String value) {
        if (value == null) {
            return "";
        }
        StringBuilder result = new StringBuilder(value.length());
        boolean pendingSpace = false;
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            if (Character.isWhitespace(ch) || Character.isSpaceChar(ch) || ch == '\uFEFF') {
                pendingSpace = result.length() > 0;
                continue;
            }
            if (pendingSpace) {
                result.append(' ');
                pendingSpace = false;
            }
            result.append(ch);
        }
        return result.toString();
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
