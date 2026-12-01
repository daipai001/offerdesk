package com.offerdesk.module.user.match.service.impl;

import com.offerdesk.module.user.match.service.AiAnalysisService;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.offerdesk.common.api.BizException;
import com.offerdesk.common.api.ErrorCode;
import com.offerdesk.common.ratelimit.RateLimitService;
import com.offerdesk.common.web.RequestContext;
import com.offerdesk.common.ai.AiClient;
import com.offerdesk.module.user.ai.service.AiGate;
import com.offerdesk.module.user.ai.service.AiUsageService;
import com.offerdesk.module.user.account.service.AccountWriteGuard;
import com.offerdesk.module.user.match.domain.entity.AiAnalysisEntity;
import com.offerdesk.module.user.job.domain.entity.JobEntity;
import com.offerdesk.module.user.match.domain.entity.MatchReportEntity;
import com.offerdesk.module.user.resume.domain.entity.ResumeVersionEntity;
import com.offerdesk.module.user.match.mapper.AiAnalysisMapper;
import com.offerdesk.module.user.job.mapper.JobMapper;
import com.offerdesk.module.user.match.mapper.MatchReportMapper;
import com.offerdesk.module.user.resume.mapper.ResumeMapper;
import com.offerdesk.module.user.match.domain.vo.AiAnalysisVO;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import com.offerdesk.module.user.account.service.DesensitizeService;

import com.offerdesk.common.util.UserTime;
/**
 * 报告 AI 解读：把不可变报告、岗位原文和简历快照交给模型，
 * 生成「摘要 / 优势 / 风险 / 行动建议」。
 *
 * <p>模型只做解释和建议，不重新计算匹配分；报告分数与门槛判断保持不变。</p>
 */
@Service
public class AiAnalysisServiceImpl implements AiAnalysisService {

    private static final String KIND = "MATCH_REVIEW";
    private static final int MAX_JD_CHARS = 3000;
    private static final int MAX_REPORT_ITEMS = 30;
    private static final int MAX_RESUME_ITEMS = 20;
    private static final int MAX_ITEM_CHARS = 300;
    /** 摘要 + 优势/风险/行动建议的完整 JSON，1600 tokens 容易被截断。 */
    private static final int ANALYSIS_MAX_TOKENS = 4096;
    private static final String SYSTEM_PROMPT = """
            你是求职投递分析助手，只输出一个 JSON 对象，不要 markdown、不要解释。
            JSON 结构：{"summary":string,"strengths":[string],"risks":[string],"actions":[string]}
            要求：
            1. summary 用 2-3 句话说明岗位与画像/简历的整体匹配情况。
            2. strengths 最多 4 条，必须有输入中的报告证据或简历经历支撑。
            3. risks 最多 4 条，指出硬门槛、偏好项或证据缺口。
            4. actions 最多 4 条，必须具体可执行，例如补一条什么证据、先确认什么信息。
            5. 不要修改、重算或质疑输入的匹配分；不要编造简历中没有的经历。
            """;

    private final AiAnalysisMapper analysisMapper;
    private final MatchReportMapper reportMapper;
    private final JobMapper jobMapper;
    private final ResumeMapper resumeMapper;
    private final DesensitizeService desensitizeService;
    private final AiClient aiClient;
    private final AiGate aiGate;
    private final AiUsageService aiUsageService;
    private final ObjectMapper objectMapper;
    private final RateLimitService rateLimitService;
    private final AccountWriteGuard accountWriteGuard;

    public AiAnalysisServiceImpl(AiAnalysisMapper analysisMapper, MatchReportMapper reportMapper,
            JobMapper jobMapper, ResumeMapper resumeMapper, DesensitizeService desensitizeService,
            AiClient aiClient, AiGate aiGate,
            AiUsageService aiUsageService, ObjectMapper objectMapper,
            RateLimitService rateLimitService, AccountWriteGuard accountWriteGuard) {
        this.analysisMapper = analysisMapper;
        this.reportMapper = reportMapper;
        this.jobMapper = jobMapper;
        this.resumeMapper = resumeMapper;
        this.desensitizeService = desensitizeService;
        this.aiClient = aiClient;
        this.aiGate = aiGate;
        this.aiUsageService = aiUsageService;
        this.objectMapper = objectMapper;
        this.rateLimitService = rateLimitService;
        this.accountWriteGuard = accountWriteGuard;
    }

    /** 读取已生成的 AI 分析；没有生成过时返回 null。 */
    public AiAnalysisVO get(long reportId) {
        long userId = RequestContext.requireUserId();
        requireReport(userId, reportId);
        AiAnalysisEntity entity = analysisMapper.find(userId, reportId, KIND);
        return entity == null ? null : toVO(entity);
    }

    /**
     * 生成（或覆盖）AI 分析。模型不可用、输出无效时返回 50301。
     */
    public AiAnalysisVO generate(long reportId) {
        long userId = RequestContext.requireUserId();
        rateLimitService.checkUserStrict("ai-analysis", userId, 5, Duration.ofMinutes(10));
        accountWriteGuard.requireWritable(userId);
        MatchReportEntity report = requireReport(userId, reportId);
        aiGate.requireText(userId);
        JobEntity job = jobMapper.findById(userId, report.jobId);
        ResumeVersionEntity version = report.resumeVersionId == null ? null
                : resumeMapper.findVersion(userId, report.resumeVersionId);

        String userPrompt = buildPrompt(userId, report, job, version);
        AiClient.AiCompletion completion = aiClient.completeWithUsage(
                SYSTEM_PROMPT, userPrompt, Math.max(aiClient.maxTokens(), ANALYSIS_MAX_TOKENS));
        // 模型调用期间用户可能已注销；注销是物理删除，不能在删除后再写回分析或用量。
        accountWriteGuard.requireWritable(userId);
        if (reportMapper.findById(userId, reportId) == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "报告已随账号删除");
        }
        aiUsageService.record(userId, "AI_ANALYSIS", reportId, aiClient.model(),
                completion, true, null);
        Analysis analysis = parseAnalysis(completion.content());
        if (analysis.isEmpty()) {
            throw new BizException(ErrorCode.MODEL_UNAVAILABLE, "AI 未返回有效分析，请稍后重试");
        }

        AiAnalysisEntity entity = new AiAnalysisEntity();
        entity.userId = userId;
        entity.reportId = reportId;
        entity.kind = KIND;
        entity.content = toContentJson(analysis);
        entity.model = aiClient.model();
        analysisMapper.upsert(entity);
        return toVO(analysisMapper.find(userId, reportId, KIND));
    }

    private MatchReportEntity requireReport(long userId, long reportId) {
        MatchReportEntity report = reportMapper.findById(userId, reportId);
        if (report == null) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        return report;
    }

    /**
     * 组装输入：岗位摘要 + 报告分数/门槛/逐项判断 + 画像快照 + 脱敏后的简历经历。
     * 用 JSON 传给模型，避免自然语言拼接造成字段歧义。
     */
    private String buildPrompt(long userId, MatchReportEntity report, JobEntity job,
            ResumeVersionEntity version) {
        Map<String, Object> payload = new LinkedHashMap<>();

        Map<String, Object> jobSummary = new LinkedHashMap<>();
        if (job != null) {
            jobSummary.put("title", job.title);
            jobSummary.put("company", job.company);
            jobSummary.put("city", job.city);
            jobSummary.put("salary_range", job.salaryRange);
            jobSummary.put("job_family", job.jobFamily);
            jobSummary.put("jd_text", truncate(
                    desensitizeService.maskForUser(userId, job.jdRaw), MAX_JD_CHARS));
        }
        payload.put("job", jobSummary);

        Map<String, Object> score = new LinkedHashMap<>();
        score.put("score", report.score);
        score.put("raw_score", report.rawScore);
        score.put("capped", Boolean.TRUE.equals(report.capped));
        score.put("cap_score", report.capScore);
        score.put("cap_reason", report.capReason);
        score.put("coverage_ratio", report.coverageRatio);
        score.put("gate_score", report.gateScore);
        payload.put("score", score);

        JsonNode snapshot = readTree(report.inputSnapshot);
        payload.put("gate_items", snapshot == null ? List.of()
                : toPlainList(snapshot.path("gate_items"), 10));
        payload.put("profile", snapshot == null ? null : toPlain(snapshot.path("profile")));
        payload.put("requirements", itemRows(report.items, MAX_REPORT_ITEMS,
                List.of("content", "req_type", "weight", "judgement", "reason")));
        payload.put("gaps", itemRows(report.gaps, MAX_REPORT_ITEMS,
                List.of("title", "suggestion")));
        payload.put("resume_items", resumeRows(userId, version));

        try {
            return objectMapper.writeValueAsString(payload);
        } catch (Exception ex) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "AI 分析输入组装失败");
        }
    }

    /** 简历快照先整体脱敏，再截断条目正文，避免逐条查询用户设置。 */
    private List<Map<String, Object>> resumeRows(long userId, ResumeVersionEntity version) {
        List<Map<String, Object>> rows = new ArrayList<>();
        if (version == null || version.itemSnapshot == null) {
            return rows;
        }
        String masked = desensitizeService.maskForUser(userId, version.itemSnapshot);
        JsonNode items = readTree(masked);
        if (items == null || !items.isArray()) {
            return rows;
        }
        for (JsonNode item : items) {
            if (rows.size() >= MAX_RESUME_ITEMS) {
                break;
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("category", item.path("category").asText(""));
            row.put("title", item.path("title").asText(""));
            row.put("content", truncate(item.path("content").asText(""), MAX_ITEM_CHARS));
            row.put("metrics", item.path("metrics").asText(""));
            row.put("skill_tags", toPlainList(item.path("skill_tags"), 10));
            rows.add(row);
        }
        return rows;
    }

    private List<Map<String, Object>> itemRows(String json, int limit, List<String> fields) {
        JsonNode root = readTree(json);
        List<Map<String, Object>> rows = new ArrayList<>();
        if (root == null || !root.isArray()) {
            return rows;
        }
        for (JsonNode node : root) {
            if (rows.size() >= limit) {
                break;
            }
            Map<String, Object> row = new LinkedHashMap<>();
            for (String field : fields) {
                row.put(field, node.path(field).asText(""));
            }
            rows.add(row);
        }
        return rows;
    }

    private Analysis parseAnalysis(String output) {
        JsonNode node = aiClient.readJson(output);
        String summary = truncate(node.path("summary").asText(""), 600);
        List<String> strengths = stringList(node.get("strengths"), 4, 160);
        List<String> risks = stringList(node.get("risks"), 4, 160);
        List<String> actions = stringList(node.get("actions"), 4, 160);
        return new Analysis(summary, strengths, risks, actions);
    }

    private String toContentJson(Analysis analysis) {
        Map<String, Object> content = new LinkedHashMap<>();
        content.put("summary", analysis.summary());
        content.put("strengths", analysis.strengths());
        content.put("risks", analysis.risks());
        content.put("actions", analysis.actions());
        try {
            return objectMapper.writeValueAsString(content);
        } catch (Exception ex) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "AI 分析结果序列化失败");
        }
    }

    private AiAnalysisVO toVO(AiAnalysisEntity entity) {
        JsonNode node = readTree(entity.content);
        String summary = node == null ? "" : node.path("summary").asText("");
        List<String> strengths = node == null ? List.of() : stringList(node.get("strengths"), 10, 500);
        List<String> risks = node == null ? List.of() : stringList(node.get("risks"), 10, 500);
        List<String> actions = node == null ? List.of() : stringList(node.get("actions"), 10, 500);
        return new AiAnalysisVO(Long.toString(entity.reportId), summary, strengths, risks, actions,
                entity.model, UserTime.toOffset(entity.createdAt));
    }

    private List<String> stringList(JsonNode array, int limit, int maxLength) {
        List<String> values = new ArrayList<>();
        if (array == null || !array.isArray()) {
            return values;
        }
        for (JsonNode node : array) {
            String value = truncate(node.asText("").trim(), maxLength);
            if (!value.isBlank()) {
                values.add(value);
            }
            if (values.size() >= limit) {
                break;
            }
        }
        return values;
    }

    private List<Object> toPlainList(JsonNode array, int limit) {
        List<Object> values = new ArrayList<>();
        if (array == null || !array.isArray()) {
            return values;
        }
        for (JsonNode node : array) {
            if (values.size() >= limit) {
                break;
            }
            values.add(toPlain(node));
        }
        return values;
    }

    private Object toPlain(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return null;
        }
        return objectMapper.convertValue(node, Object.class);
    }

    private JsonNode readTree(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readTree(json);
        } catch (Exception ex) {
            return null;
        }
    }

private String truncate(String value, int maxLength) {
        if (value == null) {
            return "";
        }
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }

    private record Analysis(String summary, List<String> strengths, List<String> risks,
            List<String> actions) {

        boolean isEmpty() {
            return summary.isBlank() && strengths.isEmpty() && risks.isEmpty() && actions.isEmpty();
        }
    }
}
