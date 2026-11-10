package com.offerdesk.module.user.resume.service.impl;

import com.offerdesk.module.user.resume.service.ResumeOptimizationService;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.offerdesk.common.api.BizException;
import com.offerdesk.common.api.ErrorCode;
import com.offerdesk.common.ratelimit.RateLimitService;
import com.offerdesk.common.web.RequestContext;
import com.offerdesk.common.ai.AiClient;
import com.offerdesk.module.user.ai.service.AiGate;
import com.offerdesk.common.ai.AiUnavailableException;
import com.offerdesk.module.user.ai.service.AiUsageService;
import com.offerdesk.module.user.resume.domain.dto.ResumeOptimizationAcceptRequest;
import com.offerdesk.module.user.resume.domain.dto.ResumeOptimizationRequest;
import com.offerdesk.module.user.job.domain.entity.JobEntity;
import com.offerdesk.module.user.match.domain.entity.MatchReportEntity;
import com.offerdesk.module.user.resume.domain.entity.ResumeOptimizationEntity;
import com.offerdesk.module.user.resume.domain.entity.ResumeVersionEntity;
import com.offerdesk.module.user.job.mapper.JobMapper;
import com.offerdesk.module.user.match.mapper.MatchReportMapper;
import com.offerdesk.module.user.resume.mapper.ResumeMapper;
import com.offerdesk.module.user.resume.mapper.ResumeOptimizationMapper;
import com.offerdesk.module.user.resume.domain.vo.ResumeOptimizationVO;
import com.offerdesk.module.user.resume.domain.vo.ResumeVersionVO;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.offerdesk.module.user.account.service.DesensitizeService;
import com.offerdesk.module.user.resume.service.ResumeService;

/**
 * 岗位定制优化：根据匹配报告的缺口，从现有能力条目里生成安全的改写建议。
 *
 * <p>建议只允许改写已有事实（调整措辞、把已有技能标签写进正文），禁止编造经历或数字。
 * AI 不可用时退回规则建议；接受建议只生成新的简历版本快照，来源版本保持不变。</p>
 */
@Service
public class ResumeOptimizationServiceImpl implements ResumeOptimizationService {

    private static final Logger log = LoggerFactory.getLogger(ResumeOptimizationService.class);
    private static final ZoneId USER_ZONE = ZoneId.of("Asia/Shanghai");
    private static final String RULE_VERSION = "opt-rule-v1";
    private static final String AI_VERSION = "opt-ai-v1";
    private static final int MAX_SUGGESTIONS = 5;
    /**
     * 优化建议包含多条完整正文，1600 tokens 会在 JSON 中途截断，
     * 导致模型调用成功但解析失败、静默退回 RULE。单独给足输出预算。
     */
    private static final int OPTIMIZATION_MAX_TOKENS = 4096;
    private static final int MAX_PROPOSED_LENGTH = 5000;
    private static final int MAX_SUMMARY_LENGTH = 512;
    private static final int MAX_VERSION_NAME_LENGTH = 32;
    private static final Pattern TOKEN_PATTERN = Pattern.compile("[A-Za-z][A-Za-z0-9+#./-]{1,}");
    private static final List<String> SKILL_WORDS = List.of(
            "java", "spring", "mysql", "redis", "rabbitmq", "kafka", "mybatis", "dubbo", "docker",
            "kubernetes", "k8s", "linux", "python", "go", "sql", "mongodb", "elasticsearch",
            "分布式", "高并发", "微服务", "消息队列", "缓存", "幂等", "分库分表", "性能优化",
            "数据分析", "数据仓库", "机器学习", "算法", "云原生", "容器", "监控", "自动化",
            "项目管理", "用户增长", "运营", "产品", "设计", "销售", "客户", "英语");
    private static final String SYSTEM_PROMPT = """
            你是简历岗位定制助手，只输出一个 JSON 对象，不要 markdown、不要解释。
            JSON 结构：
            {"summary":string,"suggestions":[{"resume_item_id":string,"requirement_id":string|null,
             "original":string,"proposed":string,"rationale":string,"evidence_item_ids":[string]}]}
            规则：
            1. 只能改写 resume_items 中已有的条目，禁止新增公司、项目、经历、数字或技能。
            2. proposed 是改写后的完整正文，必须保留原条目已有事实，只能调整措辞、顺序，
               或把已有 skill_tags 写进正文。
            3. 每条建议必须指向一个真实存在的 resume_item_id，最多 5 条。
            4. requirement_id 只能取 requirements 中已有的 id，无法对应时填 null。
            5. 优先处理 judgement 为 MISSING / PARTIAL 的要求；MET 的要求只在能明显
               强化已有证据时改写。
            6. 没有可安全改写的条目时，suggestions 返回空数组，并在 summary 说明原因。
            """;

    private final ResumeOptimizationMapper optimizationMapper;
    private final JobMapper jobMapper;
    private final ResumeMapper resumeMapper;
    private final MatchReportMapper reportMapper;
    private final DesensitizeService desensitizeService;
    private final AiClient aiClient;
    private final AiGate aiGate;
    private final AiUsageService aiUsageService;
    private final ObjectMapper objectMapper;
    private final RateLimitService rateLimitService;
    private final ResumeService resumeService;

    public ResumeOptimizationServiceImpl(ResumeOptimizationMapper optimizationMapper, JobMapper jobMapper,
            ResumeMapper resumeMapper, MatchReportMapper reportMapper,
            DesensitizeService desensitizeService,
            AiClient aiClient, AiGate aiGate, AiUsageService aiUsageService,
            ObjectMapper objectMapper, RateLimitService rateLimitService, ResumeService resumeService) {
        this.optimizationMapper = optimizationMapper;
        this.jobMapper = jobMapper;
        this.resumeMapper = resumeMapper;
        this.reportMapper = reportMapper;
        this.desensitizeService = desensitizeService;
        this.aiClient = aiClient;
        this.aiGate = aiGate;
        this.aiUsageService = aiUsageService;
        this.objectMapper = objectMapper;
        this.rateLimitService = rateLimitService;
        this.resumeService = resumeService;
    }

    /**
     * 创建优化任务并同步生成建议。engine=LLM 时失败直接报 50301；
     * AUTO 在 AI 不可用时自动退回规则建议。
     */
    public ResumeOptimizationVO create(ResumeOptimizationRequest request) {
        long userId = RequestContext.requireUserId();
        rateLimitService.checkUserStrict("resume-optimization", userId, 5, Duration.ofMinutes(10));
        long jobId = parseId(request.jobId(), "job_id");
        long sourceVersionId = parseId(request.sourceResumeVersionId(), "source_resume_version_id");
        JobEntity job = jobMapper.findById(userId, jobId);
        if (job == null) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        ResumeVersionEntity source = resumeMapper.findActiveVersion(userId, sourceVersionId);
        if (source == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "简历版本不存在或所属简历已删除");
        }
        MatchReportEntity report = resolveReport(userId, jobId, sourceVersionId, request.reportId());
        if (report.resumeVersionId == null || report.resumeVersionId.longValue() != sourceVersionId) {
            throw new BizException(ErrorCode.INVALID_PARAM, "报告与简历版本不一致");
        }

        List<Map<String, Object>> resumeItems = readMapList(source.itemSnapshot);
        if (resumeItems.isEmpty()) {
            throw new BizException(ErrorCode.INVALID_PARAM, "当前简历版本没有能力条目");
        }
        List<Gap> gaps = gaps(report.items);
        String requested = normalizeEngine(request.engine());
        if ("LLM".equals(requested)) {
            aiGate.requireText(userId);
        }

        String actualEngine = "RULE";
        String engineVersion = RULE_VERSION;
        String summary;
        List<ResumeOptimizationVO.Suggestion> suggestions = List.of();
        if (!"RULE".equals(requested) && aiGate.textAvailable(userId)) {
            long startedAt = System.nanoTime();
            try {
                // 发送给模型前按用户设置脱敏；接受时仍使用原始条目正文。
                List<Map<String, Object>> aiResumeItems = readMapList(
                        desensitizeService.maskForUser(userId, source.itemSnapshot));
                AiOutcome outcome = aiSuggest(userId, job, report, gaps, aiResumeItems);
                aiUsageService.record(userId, "RESUME_OPT", jobId, aiClient.model(),
                        outcome.usage(), true, null);
                summary = outcome.summary();
                suggestions = restoreOriginals(outcome.suggestions(), resumeItems);
                actualEngine = "LLM";
                engineVersion = AI_VERSION;
            } catch (AiUnavailableException ex) {
                long latencyMs = (System.nanoTime() - startedAt) / 1_000_000;
                aiUsageService.recordFailure(userId, "RESUME_OPT", jobId, aiClient.model(),
                        latencyMs, ex.getClass().getSimpleName());
                if ("LLM".equals(requested)) {
                    throw new BizException(ErrorCode.MODEL_UNAVAILABLE,
                            "AI 优化失败：" + ex.getMessage());
                }
                log.warn("resume optimization fallback to rule, job_id={}, reason={}",
                        jobId, ex.getMessage());
                RuleOutcome outcome = ruleSuggest(gaps, resumeItems);
                summary = outcome.summary();
                suggestions = outcome.suggestions();
            }
        } else {
            RuleOutcome outcome = ruleSuggest(gaps, resumeItems);
            summary = outcome.summary();
            suggestions = outcome.suggestions();
        }

        ResumeOptimizationEntity entity = new ResumeOptimizationEntity();
        entity.userId = userId;
        entity.jobId = jobId;
        entity.reportId = report.id;
        entity.sourceResumeVersionId = sourceVersionId;
        entity.status = "READY";
        entity.progress = 100;
        entity.summary = truncate(summary, MAX_SUMMARY_LENGTH);
        entity.suggestions = writeJson(suggestions);
        entity.inputSnapshot = inputSnapshot(job, report, sourceVersionId, gaps, actualEngine);
        entity.engine = actualEngine;
        entity.engineVersion = engineVersion;
        optimizationMapper.insert(entity);
        return toVO(optimizationMapper.findById(userId, entity.id));
    }

    /** 读取优化任务；只允许本人访问。 */
    public ResumeOptimizationVO get(long id) {
        long userId = RequestContext.requireUserId();
        ResumeOptimizationEntity entity = optimizationMapper.findById(userId, id);
        if (entity == null) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        return toVO(entity);
    }

    /**
     * 接受选中的改写建议：在来源版本快照上替换正文，生成一个独立的新版本。
     * 原能力条目和来源版本都不修改。
     */
    @Transactional
    public ResumeVersionVO accept(long id, ResumeOptimizationAcceptRequest request) {
        long userId = RequestContext.requireUserId();
        ResumeOptimizationEntity entity = optimizationMapper.findById(userId, id);
        if (entity == null) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        if (!"READY".equals(entity.status)) {
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION, "当前优化任务不是可接受状态");
        }
        List<ResumeOptimizationVO.Suggestion> suggestions = readSuggestions(entity.suggestions);
        Map<String, ResumeOptimizationVO.Suggestion> byId = new LinkedHashMap<>();
        suggestions.forEach(item -> byId.put(item.id(), item));

        List<ResumeOptimizationVO.Suggestion> selected = new ArrayList<>();
        Set<String> selectedIds = new LinkedHashSet<>();
        for (String rawId : request.selectedSuggestionIds()) {
            String suggestionId = rawId == null ? "" : rawId.trim();
            ResumeOptimizationVO.Suggestion suggestion = byId.get(suggestionId);
            if (suggestion == null) {
                throw new BizException(ErrorCode.INVALID_PARAM, "建议不存在：" + suggestionId);
            }
            if (selectedIds.add(suggestionId)) {
                selected.add(suggestion);
            }
        }
        if (selected.isEmpty()) {
            throw new BizException(ErrorCode.INVALID_PARAM, "至少选择一条建议");
        }

        Long overwriteVersionId = request.overwriteVersionId() == null
                || request.overwriteVersionId().isBlank()
                        ? null : parseId(request.overwriteVersionId(), "overwrite_version_id");
        String name = null;
        if (overwriteVersionId == null) {
            if (request.targetVersionName() == null || request.targetVersionName().isBlank()) {
                throw new BizException(ErrorCode.INVALID_PARAM, "新版本名不能为空");
            }
            name = request.targetVersionName().trim();
            if (name.length() > MAX_VERSION_NAME_LENGTH) {
                throw new BizException(ErrorCode.INVALID_PARAM, "版本名最多 32 字");
            }
        }

        ResumeVersionEntity source = resumeMapper.findActiveVersion(userId, entity.sourceResumeVersionId);
        if (source == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "来源简历版本不存在或所属简历已删除");
        }
        if (resumeMapper.lockResume(userId, source.resumeId) == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "来源简历不存在或已删除");
        }
        ResumeVersionEntity overwriteTarget = null;
        if (overwriteVersionId != null) {
            overwriteTarget = resumeMapper.findActiveVersion(userId, overwriteVersionId);
            if (overwriteTarget == null) {
                throw new BizException(ErrorCode.NOT_FOUND, "要覆盖的简历版本不存在或所属简历已删除");
            }
            if (!overwriteTarget.resumeId.equals(source.resumeId)) {
                throw new BizException(ErrorCode.INVALID_PARAM, "只能覆盖同一份简历下的版本");
            }
            if (!Boolean.TRUE.equals(overwriteTarget.isDefault)) {
                throw new BizException(ErrorCode.INVALID_PARAM, "只能覆盖当前正在展示的版本");
            }
        } else {
            if (resumeMapper.countVersions(userId, source.resumeId) >= ResumeService.MAX_VERSIONS) {
                throw new BizException(ErrorCode.INVALID_PARAM,
                        "每份简历最多 " + ResumeService.MAX_VERSIONS + " 个版本，请先删除一个历史版本再应用优化");
            }
            // 优化生成的新版本必须落到来源版本所属的那份简历下，避免跨简历混用版本名。
            if (resumeMapper.countVersionsByName(userId, source.resumeId, name) > 0) {
                throw new BizException(ErrorCode.DUPLICATE_RESOURCE, "版本名已存在，换一个名字");
            }
        }
        JsonNode snapshot = readTree(source.itemSnapshot);
        if (snapshot == null || !snapshot.isArray()) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "来源版本快照不可解析");
        }
        ArrayNode items = (ArrayNode) snapshot;
        int applied = 0;
        for (ResumeOptimizationVO.Suggestion suggestion : selected) {
            ObjectNode target = findItem(items, suggestion.resumeItemId());
            if (target == null) {
                continue;
            }
            String proposed = truncate(suggestion.proposed(), MAX_PROPOSED_LENGTH);
            target.put("content", proposed);
            target.put("updated_at", LocalDateTime.now(USER_ZONE)
                    .atZone(USER_ZONE).withZoneSameInstant(ZoneOffset.UTC).toString());
            applied++;
        }
        if (overwriteTarget != null && applied != selected.size()) {
            throw new BizException(ErrorCode.INVALID_PARAM,
                    "当前版本与本次优化来源不一致，无法覆盖；请先切换到来源版本再操作");
        }

        boolean setDefault = Boolean.TRUE.equals(request.setDefault());
        String snapshotJson = writeJson(items);
        ResumeVersionVO savedVersion;
        long savedVersionId;
        if (overwriteTarget != null) {
            // 覆盖当前版本：版本 id/名称保持不变，快照和能力库同步替换，不新增版本。
            savedVersion = resumeService.overwriteVersionSnapshot(overwriteTarget.id, snapshotJson);
            savedVersionId = overwriteTarget.id;
        } else {
            ResumeVersionEntity version = new ResumeVersionEntity();
            version.userId = userId;
            version.resumeId = source.resumeId;
            version.name = name;
            version.itemSnapshot = snapshotJson;
            // 优化版本先作为历史版本落库；需要立即使用时，再走统一的「切换版本」加载内容。
            version.isDefault = false;
            resumeMapper.insertVersion(version);
            resumeMapper.touchResume(userId, source.resumeId);
            if (setDefault) {
                resumeService.switchVersion(version.id);
            }
            ResumeVersionEntity saved = resumeMapper.findVersion(userId, version.id);
            savedVersion = new ResumeVersionVO(
                    Long.toString(saved.id),
                    saved.name,
                    Boolean.TRUE.equals(saved.isDefault),
                    items.size(),
                    toOffset(saved.createdAt));
            savedVersionId = saved.id;
        }

        String selectedJson = writeJson(new ArrayList<>(selectedIds));
        if (optimizationMapper.markAccepted(userId, id, savedVersionId, selectedJson) == 0) {
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION, "优化任务已被处理");
        }
        return savedVersion;
    }

    private MatchReportEntity resolveReport(long userId, long jobId, long sourceVersionId, String reportId) {
        if (reportId != null && !reportId.isBlank()) {
            long id = parseId(reportId, "report_id");
            MatchReportEntity report = reportMapper.findById(userId, id);
            if (report == null || !report.jobId.equals(jobId)
                    || report.resumeVersionId == null || report.resumeVersionId != sourceVersionId) {
                throw new BizException(ErrorCode.INVALID_PARAM, "报告与岗位或简历版本不一致");
            }
            return report;
        }
        MatchReportEntity report = reportMapper.findLatestByJobAndVersion(userId, jobId, sourceVersionId);
        if (report == null) {
            throw new BizException(ErrorCode.INVALID_PARAM, "请先为这个岗位和简历版本生成匹配报告");
        }
        return report;
    }

    private AiOutcome aiSuggest(long userId, JobEntity job, MatchReportEntity report,
            List<Gap> gaps, List<Map<String, Object>> resumeItems) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("job", jobPayload(userId, job));
        Map<String, Object> reportPayload = new LinkedHashMap<>();
        reportPayload.put("score", report.score);
        reportPayload.put("gate_score", report.gateScore);
        reportPayload.put("requirements", gaps.stream().map(gap -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", gap.requirementId());
            row.put("content", gap.content());
            row.put("judgement", gap.judgement());
            row.put("weight", gap.weight());
            row.put("reason", gap.reason());
            return row;
        }).toList());
        payload.put("report", reportPayload);
        payload.put("resume_items", resumeItems);
        String userPrompt = writeJson(payload);
        AiClient.AiCompletion completion = aiClient.completeWithUsage(
                SYSTEM_PROMPT, userPrompt, Math.max(aiClient.maxTokens(), OPTIMIZATION_MAX_TOKENS));
        JsonNode root = aiClient.readJson(completion.content());
        String summary = truncate(root.path("summary").asText(""), MAX_SUMMARY_LENGTH);
        List<ResumeOptimizationVO.Suggestion> suggestions = parseAiSuggestions(
                root.get("suggestions"), resumeItems, gaps);
        if (summary.isBlank()) {
            summary = suggestions.isEmpty()
                    ? "当前没有可以安全改写的已有证据，请先补充缺口对应的经历。"
                    : "已根据现有证据生成 " + suggestions.size() + " 条改写建议。";
        }
        return new AiOutcome(summary, suggestions, completion);
    }

    private List<ResumeOptimizationVO.Suggestion> parseAiSuggestions(JsonNode array,
            List<Map<String, Object>> resumeItems, List<Gap> gaps) {
        List<ResumeOptimizationVO.Suggestion> suggestions = new ArrayList<>();
        if (array == null || !array.isArray()) {
            return suggestions;
        }
        Map<String, Map<String, Object>> itemsById = new LinkedHashMap<>();
        for (Map<String, Object> item : resumeItems) {
            itemsById.put(String.valueOf(item.get("id")), item);
        }
        Set<String> gapIds = new LinkedHashSet<>();
        gaps.forEach(gap -> gapIds.add(gap.requirementId()));
        Set<String> usedItems = new LinkedHashSet<>();
        int index = 1;
        for (JsonNode node : array) {
            if (suggestions.size() >= MAX_SUGGESTIONS) {
                break;
            }
            String itemId = node.path("resume_item_id").asText("");
            Map<String, Object> item = itemsById.get(itemId);
            String proposed = truncate(node.path("proposed").asText("").trim(), MAX_PROPOSED_LENGTH);
            // 脱敏占位符不能写回简历，避免把 [手机号已脱敏] 当成正文。
            if (item == null || proposed.isBlank() || proposed.contains("已脱敏")
                    || !usedItems.add(itemId)) {
                continue;
            }
            String requirementId = node.path("requirement_id").asText("");
            if (!gapIds.contains(requirementId)) {
                requirementId = null;
            }
            String original = node.path("original").asText("");
            if (original.isBlank()) {
                original = String.valueOf(item.get("content"));
            }
            suggestions.add(new ResumeOptimizationVO.Suggestion(
                    "sug_" + index++,
                    itemId,
                    requirementId,
                    truncate(original, MAX_PROPOSED_LENGTH),
                    proposed,
                    truncate(node.path("rationale").asText(""), 300),
                    stringList(node.get("evidence_item_ids"), itemsById.keySet())));
        }
        return suggestions;
    }

    /**
     * 规则建议：只在条目已有技能标签没有写进正文时，把标签补进正文。
     * 这是可验证的改动，不会新增事实。
     */
    private RuleOutcome ruleSuggest(List<Gap> gaps, List<Map<String, Object>> resumeItems) {
        List<ResumeOptimizationVO.Suggestion> suggestions = new ArrayList<>();
        Set<String> usedItems = new LinkedHashSet<>();
        int index = 1;
        for (Gap gap : gaps) {
            if (suggestions.size() >= MAX_SUGGESTIONS) {
                break;
            }
            // 规则模式只改真实缺口；MET 项交给 AI 做措辞强化。
            if ("MET".equals(gap.judgement())) {
                continue;
            }
            Set<String> keywords = keywords(gap.content());
            if (keywords.isEmpty()) {
                continue;
            }
            Map<String, Object> best = null;
            List<String> bestTags = List.of();
            int bestScore = 0;
            for (Map<String, Object> item : resumeItems) {
                if (usedItems.contains(String.valueOf(item.get("id")))) {
                    continue;
                }
                String text = (String.valueOf(item.get("title")) + " "
                        + String.valueOf(item.get("content")) + " "
                        + item.get("skill_tags")).toLowerCase(Locale.ROOT);
                List<String> tags = stringListValue(item.get("skill_tags"));
                int score = 0;
                List<String> missingTags = new ArrayList<>();
                for (String keyword : keywords) {
                    if (text.contains(keyword)) {
                        score++;
                    }
                    for (String tag : tags) {
                        String normalized = tag.toLowerCase(Locale.ROOT);
                        boolean matches = normalized.contains(keyword) || keyword.contains(normalized);
                        if (matches && !String.valueOf(item.get("content")).toLowerCase(Locale.ROOT)
                                .contains(normalized) && !missingTags.contains(tag)) {
                            missingTags.add(tag);
                        }
                    }
                }
                if (score > bestScore && !missingTags.isEmpty()) {
                    bestScore = score;
                    best = item;
                    bestTags = missingTags;
                }
            }
            if (best == null) {
                continue;
            }
            String content = String.valueOf(best.get("content"));
            String proposed = truncate(content + "；相关技能：" + String.join("、", bestTags),
                    MAX_PROPOSED_LENGTH);
            String itemId = String.valueOf(best.get("id"));
            suggestions.add(new ResumeOptimizationVO.Suggestion(
                    "sug_" + index++,
                    itemId,
                    gap.requirementId(),
                    content,
                    proposed,
                    "把能力库中已有的技能标签写进正文，提升这条要求的证据覆盖；未新增事实。",
                    List.of(itemId)));
            usedItems.add(itemId);
        }
        int gapCount = (int) gaps.stream().filter(gap -> !"MET".equals(gap.judgement())).count();
        String summary;
        if (suggestions.isEmpty()) {
            summary = gapCount == 0
                    ? "当前报告没有明显缺口，不需要改写简历。"
                    : "当前报告有 " + gapCount + " 条缺口，但没有可安全改写的已有证据；"
                    + "请先在能力库补充对应经历，再重新生成报告。";
        } else {
            int extra = Math.max(0, gapCount - suggestions.size());
            summary = "从现有能力条目生成 " + suggestions.size() + " 条安全改写建议；"
                    + (extra > 0 ? "另有 " + extra + " 条缺口需要补充新证据。" : "缺口已能被现有证据覆盖。");
        }
        return new RuleOutcome(summary, suggestions);
    }

    private Set<String> keywords(String content) {
        Set<String> values = new LinkedHashSet<>();
        String lower = content == null ? "" : content.toLowerCase(Locale.ROOT);
        for (String word : SKILL_WORDS) {
            if (lower.contains(word)) {
                values.add(word);
            }
        }
        Matcher matcher = TOKEN_PATTERN.matcher(content == null ? "" : content);
        while (matcher.find()) {
            String token = matcher.group().toLowerCase(Locale.ROOT);
            if (token.length() >= 2) {
                values.add(token);
            }
        }
        return values;
    }

    /** AI 输入使用脱敏后的正文，展示与接受时换回原始正文，避免脱敏占位符落进版本。 */
    private List<ResumeOptimizationVO.Suggestion> restoreOriginals(
            List<ResumeOptimizationVO.Suggestion> suggestions, List<Map<String, Object>> actualItems) {
        Map<String, Map<String, Object>> byId = new LinkedHashMap<>();
        for (Map<String, Object> item : actualItems) {
            byId.put(String.valueOf(item.get("id")), item);
        }
        List<ResumeOptimizationVO.Suggestion> result = new ArrayList<>();
        for (ResumeOptimizationVO.Suggestion suggestion : suggestions) {
            Map<String, Object> item = byId.get(suggestion.resumeItemId());
            if (item == null) {
                continue;
            }
            result.add(new ResumeOptimizationVO.Suggestion(
                    suggestion.id(),
                    suggestion.resumeItemId(),
                    suggestion.requirementId(),
                    String.valueOf(item.get("content")),
                    suggestion.proposed(),
                    suggestion.rationale(),
                    suggestion.evidenceItemIds()));
        }
        return result;
    }

    private Map<String, Object> jobPayload(long userId, JobEntity job) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("title", job.title);
        row.put("company", job.company);
        row.put("city", job.city);
        row.put("salary_range", job.salaryRange);
        row.put("job_family", job.jobFamily);
        String jd = desensitizeService.maskForUser(userId, job.jdRaw);
        row.put("jd_text", truncate(jd, 3000));
        return row;
    }

    private String inputSnapshot(JobEntity job, MatchReportEntity report, long sourceVersionId,
            List<Gap> gaps, String engine) {
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("job_version", job.version);
        snapshot.put("report_id", report.id);
        snapshot.put("resume_version", sourceVersionId);
        snapshot.put("gap_count", gaps.size());
        snapshot.put("engine", engine);
        return writeJson(snapshot);
    }

    private List<Gap> gaps(String itemsJson) {
        JsonNode root = readTree(itemsJson);
        List<Gap> gaps = new ArrayList<>();
        if (root == null || !root.isArray()) {
            return gaps;
        }
        for (JsonNode node : root) {
            String judgement = node.path("judgement").asText("");
            if (!"MISSING".equals(judgement) && !"PARTIAL".equals(judgement)
                    && !"MET".equals(judgement)) {
                continue;
            }
            gaps.add(new Gap(
                    node.path("requirement_id").asText(""),
                    node.path("content").asText(""),
                    judgement,
                    node.path("weight").asInt(1),
                    node.path("reason").asText("")));
        }
        // 缺口优先，其次必须项；MET 排在最后，只用于强化措辞。
        gaps.sort((a, b) -> {
            int byGap = Boolean.compare("MET".equals(a.judgement()), "MET".equals(b.judgement()));
            if (byGap != 0) {
                return byGap;
            }
            return Integer.compare(b.weight(), a.weight());
        });
        return gaps;
    }

    private ObjectNode findItem(ArrayNode items, String itemId) {
        for (JsonNode item : items) {
            if (item.isObject() && itemId.equals(item.path("id").asText())) {
                return (ObjectNode) item;
            }
        }
        return null;
    }

    private List<String> stringList(JsonNode array, Set<String> allowed) {
        List<String> values = new ArrayList<>();
        if (array == null || !array.isArray()) {
            return values;
        }
        for (JsonNode node : array) {
            String value = node.asText("");
            if (allowed.contains(value) && !values.contains(value)) {
                values.add(value);
            }
        }
        return values;
    }

    private List<String> stringListValue(Object value) {
        if (value == null) {
            return List.of();
        }
        if (value instanceof List<?> list) {
            return list.stream().map(String::valueOf).toList();
        }
        return List.of(String.valueOf(value));
    }

    private ResumeOptimizationVO toVO(ResumeOptimizationEntity entity) {
        return new ResumeOptimizationVO(
                Long.toString(entity.id),
                Long.toString(entity.jobId),
                entity.reportId == null ? null : Long.toString(entity.reportId),
                Long.toString(entity.sourceResumeVersionId),
                entity.targetResumeVersionId == null ? null : Long.toString(entity.targetResumeVersionId),
                entity.status,
                entity.progress == null ? 0 : entity.progress,
                entity.summary,
                readSuggestions(entity.suggestions),
                readStringList(entity.selectedSuggestionIds),
                entity.engine,
                entity.engineVersion,
                entity.errorCode,
                toOffset(entity.createdAt),
                toOffset(entity.acceptedAt));
    }

    private List<ResumeOptimizationVO.Suggestion> readSuggestions(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<List<ResumeOptimizationVO.Suggestion>>() {
            });
        } catch (Exception ex) {
            return List.of();
        }
    }

    private List<String> readStringList(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<List<String>>() {
            });
        } catch (Exception ex) {
            return List.of();
        }
    }

    private List<Map<String, Object>> readMapList(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<List<Map<String, Object>>>() {
            });
        } catch (Exception ex) {
            return List.of();
        }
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

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception ex) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "优化数据序列化失败");
        }
    }

    private String normalizeEngine(String engine) {
        String value = engine == null ? "" : engine.trim().toUpperCase(Locale.ROOT);
        if ("LLM".equals(value) || "RULE".equals(value)) {
            return value;
        }
        return "AUTO";
    }

    private long parseId(String value, String field) {
        try {
            return Long.parseLong(value == null ? "" : value.trim());
        } catch (NumberFormatException ex) {
            throw new BizException(ErrorCode.INVALID_PARAM, field + " 非法");
        }
    }

    private OffsetDateTime toOffset(LocalDateTime value) {
        return value == null ? null
                : value.atOffset(ZoneOffset.UTC).atZoneSameInstant(USER_ZONE).toOffsetDateTime();
    }

    private String truncate(String value, int maxLength) {
        if (value == null) {
            return "";
        }
        String trimmed = value.trim();
        return trimmed.length() <= maxLength ? trimmed : trimmed.substring(0, maxLength);
    }

    private record Gap(String requirementId, String content, String judgement, int weight, String reason) {
    }

    private record AiOutcome(String summary, List<ResumeOptimizationVO.Suggestion> suggestions,
            AiClient.AiCompletion usage) {
    }

    private record RuleOutcome(String summary, List<ResumeOptimizationVO.Suggestion> suggestions) {
    }
}
