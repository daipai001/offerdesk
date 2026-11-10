package com.offerdesk.module.user.job.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.offerdesk.common.ai.AiClient;
import com.offerdesk.common.ai.AiUnavailableException;
import com.offerdesk.common.ai.config.AiProperties;
import com.offerdesk.module.user.job.support.JobFamilySupport;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * AI 版 JD 抽取：只做结构化，不计算任何匹配分。
 *
 * <p>模型输出必须满足约定 JSON；字段缺失时用标题提示或规则分类兜底。
 * 任何异常都抛 {@link AiUnavailableException}，由 JobService 回退到规则解析。</p>
 */
@Service
public class AiJobParseService {

    private static final Logger log = LoggerFactory.getLogger(AiJobParseService.class);
    private static final ZoneId USER_ZONE = ZoneId.of("Asia/Shanghai");
    private static final int MAX_REQUIREMENTS = 30;
    private static final int MAX_JD_CHARS = 8000;
    /** 最多 30 条要求的完整 JSON 很容易超过全局 1600 tokens，单独留足输出预算。 */
    private static final int JD_PARSE_MAX_TOKENS = 4096;
    private static final Set<String> REQ_TYPES = Set.of("EDUCATION", "EXPERIENCE", "SKILL", "OTHER");
    private static final String SYSTEM_PROMPT = """
            你是招聘 JD 结构化解析器，只输出一个 JSON 对象，不要 markdown、不要解释。
            JSON 结构：
            {"company":string|null,"title":string|null,"city":string|null,
             "salary_range":string|null,"deadline":"YYYY-MM-DD"|null,
             "job_family":"TECH|DATA|PRODUCT|DESIGN|OPERATION|SALES|OTHER",
             "requirements":[{"content":string,"req_type":"EDUCATION|EXPERIENCE|SKILL|OTHER",
                              "weight":3,"confidence":0.9}]}
            规则：
            1. 每条 requirements 对应 JD 里的一个独立条件；同一句里的括号、斜杠、顿号、并列技能必须放在同一条，不能拆成多条。最多 30 条，不编造原文没有的信息。
            2. 薪资保留原文（如 20-35K），城市只写城市名，截止日期无法确定时填 null。
            3. weight 只能是 1 或 3：必须项、核心要求用 3；优先、加分、更佳用 1。
            4. confidence 取 0 到 1，表示该条要求从原文抽取的确定程度。
            """;

    private final AiClient aiClient;
    private final AiProperties properties;
    private final JobParseService parseService;
    private final JobFamilySupport familySupport;

    public AiJobParseService(AiClient aiClient, AiProperties properties,
            JobParseService parseService, JobFamilySupport familySupport) {
        this.aiClient = aiClient;
        this.properties = properties;
        this.parseService = parseService;
        this.familySupport = familySupport;
    }

    /** AI 是否可用；不可用时调用方应直接走规则解析。 */
    public boolean available() {
        return aiClient.available();
    }

    /**
     * 调用模型抽取 JD 结构化字段。失败时抛 AiUnavailableException，不吞异常。
     */
    public Result parse(String rawText, String titleHint) {
        if (!available()) {
            throw new AiUnavailableException("AI 未启用或缺少 api-key 配置");
        }
        String text = rawText == null ? "" : rawText;
        if (text.length() > MAX_JD_CHARS) {
            text = text.substring(0, MAX_JD_CHARS);
        }
        String userPrompt = "岗位标题提示：" + (titleHint == null || titleHint.isBlank() ? "无" : titleHint)
                + "\nJD 原文：\n" + text;
        AiClient.AiCompletion completion = aiClient.completeWithUsage(
                SYSTEM_PROMPT, userPrompt, Math.max(properties.getMaxTokens(), JD_PARSE_MAX_TOKENS));
        JsonNode node = aiClient.readJson(completion.content());

        String company = textOf(node, "company", 128);
        String title = textOf(node, "title", 200);
        if (title == null && titleHint != null && !titleHint.isBlank()) {
            title = truncate(titleHint.trim(), 200);
        }
        if (title == null) {
            throw new AiUnavailableException("模型未返回岗位名称");
        }
        String city = textOf(node, "city", 64);
        String salary = textOf(node, "salary_range", 64);
        LocalDateTime deadline = deadlineOf(node.path("deadline").asText(""));

        // 岗位族优先用模型结果，识别不了再用标题走规则分类。
        String jobFamily = familySupport.resolve(node.path("job_family").asText(""));
        if (jobFamily == null || "OTHER".equals(jobFamily)) {
            jobFamily = parseService.classifyJobFamily(title);
        }

        List<JobParseService.ParsedRequirement> requirements = requirementsOf(node.get("requirements"));
        if (requirements.isEmpty()) {
            throw new AiUnavailableException("模型未返回有效要求项");
        }

        List<Double> confidences = new ArrayList<>();
        if (company != null) {
            confidences.add(0.9);
        }
        if (city != null) {
            confidences.add(0.9);
        }
        if (salary != null) {
            confidences.add(0.9);
        }
        if (deadline != null) {
            confidences.add(0.9);
        }
        requirements.forEach(item -> confidences.add(item.confidence().doubleValue()));
        BigDecimal avg = average(confidences);
        log.info("ai job parse ok, title={}, requirements={}", title, requirements.size());
        return new Result(new JobParseService.ParseResult(company, title, city, salary, deadline, jobFamily,
                avg, requirements), completion);
    }

    public record Result(JobParseService.ParseResult parsed, AiClient.AiCompletion usage) {
    }

    private List<JobParseService.ParsedRequirement> requirementsOf(JsonNode array) {
        List<JobParseService.ParsedRequirement> result = new ArrayList<>();
        if (array == null || !array.isArray()) {
            return result;
        }
        Set<String> seen = new LinkedHashSet<>();
        for (JsonNode node : array) {
            String content = clean(node.path("content").asText(""));
            if (content.length() < 4) {
                continue;
            }
            content = truncate(content, 200);
            if (!seen.add(content.toLowerCase(Locale.ROOT))) {
                continue;
            }
            String reqType = normalizeType(node.path("req_type").asText(""), content);
            int weight = node.path("weight").asInt(0) == 1 ? 1 : 3;
            double confidence = node.path("confidence").asDouble(0.85);
            if (!Double.isFinite(confidence)) {
                confidence = 0.85;
            }
            confidence = Math.max(0.3, Math.min(1.0, confidence));
            result.add(new JobParseService.ParsedRequirement(content, reqType, weight,
                    BigDecimal.valueOf(confidence).setScale(4, RoundingMode.HALF_UP),
                    null, null, result.size() + 1));
            if (result.size() >= MAX_REQUIREMENTS) {
                break;
            }
        }
        return result;
    }

    /** req_type 只接受系统枚举；不认识时退回规则分类。 */
    private String normalizeType(String value, String content) {
        String type = value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
        if (REQ_TYPES.contains(type)) {
            return type;
        }
        return parseService.classifyRequirement(content);
    }

    private LocalDateTime deadlineOf(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            LocalDate date = LocalDate.parse(value.trim());
            // 截止到当天 23:59:59，再换算成 UTC 入库。
            return date.atTime(23, 59, 59).atZone(USER_ZONE)
                    .withZoneSameInstant(ZoneOffset.UTC).toLocalDateTime();
        } catch (Exception ex) {
            return null;
        }
    }

    private String textOf(JsonNode node, String field, int maxLength) {
        String value = node.path(field).asText("");
        if (value.isBlank() || "null".equalsIgnoreCase(value.trim())) {
            return null;
        }
        return truncate(value.trim(), maxLength);
    }

    private String clean(String value) {
        return value == null ? "" : value.replaceAll("^[\\s\\u3000•·●○◦\\-—*]+", "").trim();
    }

    private BigDecimal average(List<Double> values) {
        if (values.isEmpty()) {
            return BigDecimal.ZERO.setScale(4, RoundingMode.HALF_UP);
        }
        double sum = values.stream().mapToDouble(Double::doubleValue).sum();
        return BigDecimal.valueOf(sum / values.size()).setScale(4, RoundingMode.HALF_UP);
    }

    private String truncate(String value, int maxLength) {
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }
}
