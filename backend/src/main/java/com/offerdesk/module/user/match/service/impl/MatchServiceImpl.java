package com.offerdesk.module.user.match.service.impl;

import com.offerdesk.module.user.match.service.MatchService;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.offerdesk.common.api.BizException;
import com.offerdesk.common.api.ErrorCode;
import com.offerdesk.common.web.RequestContext;
import com.offerdesk.module.user.match.config.MatchRuleProperties;
import com.offerdesk.module.user.match.domain.dto.MatchItemJudgementRequest;
import com.offerdesk.module.user.match.domain.dto.MatchRequest;
import com.offerdesk.module.user.job.domain.entity.JobEntity;
import com.offerdesk.module.user.match.domain.entity.MatchReportEntity;
import com.offerdesk.module.user.job.domain.entity.RequirementEntity;
import com.offerdesk.module.user.resume.domain.entity.ResumeEntity;
import com.offerdesk.module.user.resume.domain.entity.ResumeVersionEntity;
import com.offerdesk.module.user.account.domain.entity.UserEntity;
import com.offerdesk.module.user.account.domain.entity.UserProfileEntity;
import com.offerdesk.module.user.job.mapper.JobMapper;
import com.offerdesk.module.user.match.mapper.MatchReportMapper;
import com.offerdesk.module.user.job.mapper.RequirementMapper;
import com.offerdesk.module.user.resume.mapper.ResumeMapper;
import com.offerdesk.module.user.account.mapper.UserMapper;
import com.offerdesk.module.user.account.mapper.UserProfileMapper;
import com.offerdesk.module.user.match.support.CapabilityMatchEngine;
import com.offerdesk.module.user.match.support.MatchTextRules;
import com.offerdesk.module.user.match.support.SalaryParser;
import com.offerdesk.module.user.job.support.CitySupport;
import com.offerdesk.module.user.job.support.JobFamilySupport;
import com.offerdesk.module.user.job.support.RequirementSupport;
import com.offerdesk.module.user.match.domain.vo.MatchReportListResponse;
import com.offerdesk.module.user.match.domain.vo.MatchReportVO;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.offerdesk.common.settings.service.SystemSettingsService;
import com.offerdesk.module.user.resume.service.ResumeService;

import com.offerdesk.common.util.UserTime;
/**
 * 规则匹配引擎：把岗位要求项与简历版本快照逐条对齐，计算覆盖度、硬门槛和封顶分。
 *
 * <p>评分公式与需求文档一致：
 * 匹配分 = round(100 × (70% × 要求覆盖 + 30% × 硬门槛得分))；
 * 存在“接近”硬门槛时封顶 75，存在“不满足”时封顶 60。</p>
 */
@Service
public class MatchServiceImpl implements MatchService {

    private static final String ENGINE = "RULE";
    private static final int REPORT_HISTORY_LIMIT = 20;

    private final JobMapper jobMapper;
    private final RequirementMapper requirementMapper;
    private final ResumeMapper resumeMapper;
    private final ResumeService resumeService;
    private final MatchReportMapper matchReportMapper;
    private final UserMapper userMapper;
    private final UserProfileMapper profileMapper;
    private final JobFamilySupport familySupport;
    private final SystemSettingsService systemSettingsService;
    private final CapabilityMatchEngine capabilityMatchEngine;
    private final MatchRuleProperties matchRuleProperties;
    private final ObjectMapper objectMapper;

    public MatchServiceImpl(JobMapper jobMapper, RequirementMapper requirementMapper, ResumeMapper resumeMapper,
            ResumeService resumeService, MatchReportMapper matchReportMapper, UserMapper userMapper,
            UserProfileMapper profileMapper, JobFamilySupport familySupport,
            SystemSettingsService systemSettingsService, CapabilityMatchEngine capabilityMatchEngine,
            MatchRuleProperties matchRuleProperties, ObjectMapper objectMapper) {
        this.jobMapper = jobMapper;
        this.requirementMapper = requirementMapper;
        this.resumeMapper = resumeMapper;
        this.resumeService = resumeService;
        this.matchReportMapper = matchReportMapper;
        this.userMapper = userMapper;
        this.profileMapper = profileMapper;
        this.familySupport = familySupport;
        this.systemSettingsService = systemSettingsService;
        this.capabilityMatchEngine = capabilityMatchEngine;
        this.matchRuleProperties = matchRuleProperties;
        this.objectMapper = objectMapper;
    }

    /**
     * 生成匹配报告：保存不可变报告快照，并同步岗位卡片上的匹配分。
     */
    @Transactional
    public MatchReportVO generate(long jobId, MatchRequest request) {
        long userId = RequestContext.requireUserId();
        JobEntity job = jobMapper.findById(userId, jobId);
        if (job == null) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }

        String engine = request == null || request.engine() == null ? ENGINE
                : request.engine().trim().toUpperCase(Locale.ROOT);
        if (!"AUTO".equals(engine) && !ENGINE.equals(engine)) {
            throw new BizException(ErrorCode.INVALID_PARAM, "当前仅支持规则匹配（RULE）");
        }

        List<RequirementEntity> requirements = requirementMapper.listByJob(userId, jobId);
        if (requirements.isEmpty()) {
            throw new BizException(ErrorCode.INVALID_PARAM, "岗位还没有要求项，请先确认解析结果");
        }

        ResumeVersionEntity version = resolveVersion(userId,
                request == null ? null : request.resumeVersionId());
        if (version == null) {
            // 首份报告允许使用空快照，生成“基于当前有限信息”的报告，而不是阻塞用户。
            version = resumeService.ensureMatchVersion(userId);
        }
        List<EvidenceItem> evidence = parseSnapshot(version.itemSnapshot);

        UserEntity user = userMapper.findById(userId);
        if (user == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED, "账号已注销或不存在");
        }
        UserProfileEntity profile = profileMapper.findByUser(userId);
        List<GateResult> hardGates = evaluateGates(job, user, profile, requirements, evidence);
        List<GateResult> preferenceGates = evaluatePreferences(job, profile, userId);
        List<GateResult> gates = new ArrayList<>(hardGates);
        gates.addAll(preferenceGates);
        List<CapabilityMatchEngine.RequirementMatch> capabilityMatches = capabilityMatchEngine.match(
                requirements, evidence.stream()
                        .map(item -> new CapabilityMatchEngine.EvidenceView(
                                item.id(), item.title(), item.searchText(), item.tags()))
                        .toList());
        List<RequirementResult> results = new ArrayList<>();
        for (int index = 0; index < requirements.size(); index++) {
            CapabilityMatchEngine.RequirementMatch capabilityMatch = index < capabilityMatches.size()
                    ? capabilityMatches.get(index) : null;
            results.add(judgeRequirement(requirements.get(index), hardGates, capabilityMatch));
        }

        BigDecimal totalWeight = BigDecimal.ZERO;
        BigDecimal weighted = BigDecimal.ZERO;
        for (RequirementResult result : results) {
            BigDecimal weight = BigDecimal.valueOf(result.weight());
            totalWeight = totalWeight.add(weight);
            weighted = weighted.add(weight.multiply(coverageFactor(result.judgement())));
        }
        BigDecimal ratio = totalWeight.signum() == 0 ? BigDecimal.ZERO
                : weighted.divide(totalWeight, 4, RoundingMode.HALF_UP);

        // 硬门槛与偏好按配置比例合成；没有偏好数据时只用硬门槛分。
        BigDecimal hardGateScore = gateScore(hardGates);
        BigDecimal hardWeight = BigDecimal.valueOf(matchRuleProperties.getHardGateWeight());
        BigDecimal preferenceWeight = BigDecimal.valueOf(100 - matchRuleProperties.getHardGateWeight());
        BigDecimal gateScore = preferenceGates.isEmpty() ? hardGateScore
                : hardGateScore.multiply(hardWeight)
                        .add(gateScore(preferenceGates).multiply(preferenceWeight))
                        .divide(BigDecimal.valueOf(100), 4, RoundingMode.HALF_UP);

        BigDecimal raw = ratio.multiply(BigDecimal.valueOf(matchRuleProperties.getCoverageWeight()))
                .add(gateScore.multiply(BigDecimal.valueOf(matchRuleProperties.getGateWeight())));
        int rawScore = raw.setScale(0, RoundingMode.HALF_UP).intValue();
        // 只有硬门槛失败/接近才封顶；薪资与偏好不触发封顶。
        boolean gateFail = hardGates.stream().anyMatch(gate -> "FAIL".equals(gate.judgement()));
        boolean gateNear = hardGates.stream().anyMatch(gate -> "NEAR".equals(gate.judgement()));
        // 用 Integer.valueOf 避免三目表达式把 null 与 int 混合时发生拆箱空指针。
        Integer capScore = gateFail ? Integer.valueOf(matchRuleProperties.getGateFailCap())
                : gateNear ? Integer.valueOf(matchRuleProperties.getGateNearCap()) : null;
        String capReason = gateFail ? "GATE_FAIL" : gateNear ? "GATE_NEAR" : null;
        int score = Math.min(rawScore, capScore == null ? 100 : capScore);
        boolean capped = capScore != null && rawScore > capScore;

        List<MatchReportVO.GapItem> gaps = buildGaps(results);

        MatchReportEntity report = new MatchReportEntity();
        report.userId = userId;
        report.jobId = jobId;
        report.resumeVersionId = version.id;
        report.score = score;
        report.rawScore = rawScore;
        report.capped = capped;
        report.capScore = capScore;
        report.capReason = capReason;
        report.coverageWeighted = weighted.setScale(3, RoundingMode.HALF_UP);
        report.coverageTotal = totalWeight.setScale(3, RoundingMode.HALF_UP);
        report.coverageRatio = ratio;
        report.gateScore = gateScore;
        report.items = writeJson(itemsJson(results));
        report.gaps = writeJson(gaps);
        report.inputSnapshot = writeJson(inputSnapshot(job, version, evidence, gates, profile));
        report.engine = ENGINE;
        report.engineVersion = matchRuleProperties.getVersion();
        // 人工复核开关关闭时直接放行：报告不再进入管理端待复核队列
        report.reviewStatus = systemSettingsService.manualReviewEnabled() ? "PENDING" : "REVIEWED";
        matchReportMapper.insert(report);

        MatchReportEntity saved = matchReportMapper.findById(userId, report.id);
        return toVO(saved);
    }

    /** 读取报告快照；只有人工修正判定会更新分数。 */
    public MatchReportVO get(long reportId) {
        long userId = RequestContext.requireUserId();
        MatchReportEntity report = matchReportMapper.findById(userId, reportId);
        if (report == null) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        return toVO(report);
    }

    /** 岗位历史报告，最新在前。 */
    public MatchReportListResponse listByJob(long jobId) {
        long userId = RequestContext.requireUserId();
        if (jobMapper.findById(userId, jobId) == null) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        return new MatchReportListResponse(matchReportMapper.listByJob(userId, jobId, REPORT_HISTORY_LIMIT)
                .stream().map(this::toVO).toList());
    }

    /**
     * 人工修正单条要求的判定。规则无法判断的软性要求由用户确认后，立即重算
     * 覆盖度、原始分和封顶分，不重新生成整份报告。
     */
    @Transactional
    public MatchReportVO updateJudgement(long reportId, String requirementId,
            MatchItemJudgementRequest request) {
        long userId = RequestContext.requireUserId();
        String normalized = request == null || request.judgement() == null
                ? "" : request.judgement().trim().toUpperCase(Locale.ROOT);
        if (!Set.of("MET", "PARTIAL", "MISSING", "UNKNOWN").contains(normalized)) {
            throw new BizException(ErrorCode.INVALID_PARAM,
                    "判定只能是 MET、PARTIAL、MISSING 或 UNKNOWN");
        }
        MatchReportEntity report = matchReportMapper.findById(userId, reportId);
        if (report == null) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        JsonNode root = readTree(report.items);
        if (root == null || !root.isArray()) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "报告条目不可解析");
        }
        ArrayNode items = (ArrayNode) root;
        // 旧报告可能还没有 soft 字段或仍保留软性要求的高权重；改判时统一按当前规则归一。
        for (JsonNode item : items) {
            if (!item.isObject()) {
                continue;
            }
            ObjectNode row = (ObjectNode) item;
            String rowContent = row.path("content").asText("");
            row.put("soft", RequirementSupport.isSoft(rowContent));
            row.put("weight", RequirementSupport.scoringWeight(rowContent,
                    row.path("weight").asInt(1), matchRuleProperties.getSoftWeight()));
        }
        ObjectNode target = findRequirementItem(items, requirementId);
        if (target == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "要求项不存在");
        }
        target.put("judgement", normalized);
        target.put("manual", true);
        target.put("reason", manualReason(normalized));

        List<RequirementResult> results = resultsOf(items);
        Long targetId = parseLongOrNull(target.path("requirement_id").asText());
        GateEvaluation gateEvaluation = reevaluateGates(userId, report, items, targetId, normalized);
        BigDecimal gateScore = gateEvaluation == null ? report.gateScore : gateEvaluation.gateScore();
        Integer capScore = gateEvaluation == null ? report.capScore : gateEvaluation.capScore();
        String capReason = gateEvaluation == null ? report.capReason : gateEvaluation.capReason();
        Recalc recalc = recalc(results, gateScore, capScore);
        report.items = writeJson(items);
        report.gaps = writeJson(buildGaps(results));
        report.coverageWeighted = recalc.weighted();
        report.coverageTotal = recalc.totalWeight();
        report.coverageRatio = recalc.ratio();
        report.rawScore = recalc.rawScore();
        report.score = recalc.score();
        report.gateScore = gateScore;
        report.capScore = capScore;
        report.capReason = capReason;
        report.capped = recalc.capped();
        if (gateEvaluation != null) {
            report.inputSnapshot = withGateItems(report.inputSnapshot, gateEvaluation.gates());
        }
        if (matchReportMapper.updateManualJudgement(report) == 0) {
            // 报告已被另一个并发改判更新，不能静默覆盖整份 JSON。
            throw new BizException(ErrorCode.VERSION_CONFLICT, "报告已被更新，请刷新后重试");
        }
        return toVO(matchReportMapper.findById(userId, reportId));
    }

    private GateEvaluation reevaluateGates(long userId, MatchReportEntity report, ArrayNode items,
            Long targetId, String judgement) {
        JobEntity job = jobMapper.findById(userId, report.jobId);
        UserEntity user = userMapper.findById(userId);
        if (job == null || user == null) {
            return null;
        }
        ResumeVersionEntity version = report.resumeVersionId == null ? null
                : resumeMapper.findVersionIncludingArchived(userId, report.resumeVersionId);
        List<EvidenceItem> evidence = version == null ? List.of() : parseSnapshot(version.itemSnapshot);
        List<RequirementEntity> requirements = new ArrayList<>();
        int sortNo = 1;
        for (JsonNode item : items) {
            RequirementEntity requirement = new RequirementEntity();
            requirement.id = parseLongOrNull(item.path("requirement_id").asText());
            requirement.userId = userId;
            requirement.jobId = report.jobId;
            requirement.content = item.path("content").asText("");
            requirement.reqType = item.path("req_type").asText("OTHER");
            requirement.weight = item.path("weight").asInt(1);
            requirement.sortNo = sortNo++;
            requirements.add(requirement);
        }
        JsonNode snapshot = readTree(report.inputSnapshot);
        UserProfileEntity profile = profileFromSnapshot(userId, snapshot);
        List<GateResult> hardGates = evaluateGates(job, user, profile, requirements, evidence);
        if (targetId != null) {
            for (int index = 0; index < hardGates.size(); index++) {
                GateResult gate = hardGates.get(index);
                if (targetId.equals(gate.requirementId())) {
                    hardGates.set(index, manualGate(gate, judgement));
                }
            }
        }
        List<GateResult> preferenceGates = evaluatePreferences(job, profile, userId);
        BigDecimal hardGateScore = gateScore(hardGates);
        BigDecimal combinedScore = preferenceGates.isEmpty() ? hardGateScore
                : hardGateScore.multiply(BigDecimal.valueOf(matchRuleProperties.getHardGateWeight()))
                        .add(gateScore(preferenceGates)
                                .multiply(BigDecimal.valueOf(100 - matchRuleProperties.getHardGateWeight())))
                        .divide(BigDecimal.valueOf(100), 4, RoundingMode.HALF_UP);
        boolean gateFail = hardGates.stream().anyMatch(gate -> "FAIL".equals(gate.judgement()));
        boolean gateNear = hardGates.stream().anyMatch(gate -> "NEAR".equals(gate.judgement()));
        Integer capScore = gateFail ? Integer.valueOf(matchRuleProperties.getGateFailCap())
                : gateNear ? Integer.valueOf(matchRuleProperties.getGateNearCap()) : null;
        String capReason = gateFail ? "GATE_FAIL" : gateNear ? "GATE_NEAR" : null;
        List<GateResult> gates = new ArrayList<>(hardGates);
        gates.addAll(preferenceGates);
        return new GateEvaluation(combinedScore, capScore, capReason, gates);
    }

    private GateResult manualGate(GateResult gate, String judgement) {
        String mapped = switch (judgement) {
            case "MET" -> "MET";
            case "PARTIAL" -> "NEAR";
            case "MISSING" -> "FAIL";
            default -> "NEAR";
        };
        return new GateResult(gate.type(), mapped, "人工修正：" + manualReason(judgement),
                gate.requirementId(), gate.evidenceItemId(), gate.evidenceTitle());
    }

    private UserProfileEntity profileFromSnapshot(long userId, JsonNode snapshot) {
        JsonNode profileNode = snapshot == null ? null : snapshot.path("profile");
        if (profileNode == null || !profileNode.isObject()) {
            return profileMapper.findByUser(userId);
        }
        UserProfileEntity profile = new UserProfileEntity();
        profile.userId = userId;
        if (profileNode.hasNonNull("years_experience")) {
            profile.yearsExperience = profileNode.get("years_experience").decimalValue();
        }
        profile.highestDegree = textOrNull(profileNode, "highest_degree");
        profile.targetCities = writeJson(readStringArray(profileNode.get("target_cities")));
        profile.expectedSalary = textOrNull(profileNode, "expected_salary");
        profile.targetFamilies = writeJson(readStringArray(profileNode.get("target_families")));
        profile.seniority = textOrNull(profileNode, "seniority");
        return profile;
    }

    private String withGateItems(String snapshotJson, List<GateResult> gates) {
        JsonNode root = readTree(snapshotJson);
        if (root == null || !root.isObject()) {
            return snapshotJson;
        }
        ObjectNode snapshot = (ObjectNode) root;
        ArrayNode rows = snapshot.putArray("gate_items");
        for (GateResult gate : gates) {
            ObjectNode row = rows.addObject();
            row.put("type", gate.type());
            row.put("judgement", gate.judgement());
            row.put("note", gate.note());
        }
        return writeJson(snapshot);
    }

    /**
     * 解析匹配用的简历版本：显式传 resume_version_id 时按 id 取；
     * 否则用「当前简历」的默认版本（用户可能维护了多份简历）。
     */
    private ResumeVersionEntity resolveVersion(long userId, String resumeVersionId) {
        if (resumeVersionId != null && !resumeVersionId.isBlank()) {
            long id = parseId(resumeVersionId, "resume_version_id");
            ResumeVersionEntity version = resumeMapper.findActiveVersion(userId, id);
            if (version == null) {
                throw new BizException(ErrorCode.NOT_FOUND, "简历版本不存在或所属简历已删除");
            }
            return version;
        }
        ResumeEntity current = resumeMapper.findCurrentResume(userId);
        return current == null ? null : resumeMapper.findDefaultVersion(userId, current.id);
    }

    private List<EvidenceItem> parseSnapshot(String snapshot) {
        if (snapshot == null || snapshot.isBlank()) {
            return List.of();
        }
        try {
            JsonNode root = objectMapper.readTree(snapshot);
            if (root == null || !root.isArray()) {
                return List.of();
            }
            List<EvidenceItem> items = new ArrayList<>();
            for (JsonNode node : root) {
                items.add(new EvidenceItem(
                        node.path("id").asText(""),
                        node.path("category").asText(""),
                        node.path("title").asText(""),
                        node.path("content").asText(""),
                        textOrNull(node, "metrics"),
                        readStringArray(node.get("skill_tags")),
                        readStringArray(node.get("raw_tags"))));
            }
            return items;
        } catch (JsonProcessingException ex) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "简历版本快照解析失败");
        }
    }

    /**
     * 硬门槛优先读画像字段；画像未填写时再退回 users.city、能力库学历与经验关键词。
     */
    private List<GateResult> evaluateGates(JobEntity job, UserEntity user, UserProfileEntity profile,
            List<RequirementEntity> requirements, List<EvidenceItem> evidence) {
        List<GateResult> gates = new ArrayList<>();
        GateResult city = cityGate(job, user, profile);
        if (city != null) {
            gates.add(city);
        }
        GateResult education = educationGate(requirements, evidence, profile);
        if (education != null) {
            gates.add(education);
        }
        GateResult experience = experienceGate(requirements, evidence, profile);
        if (experience != null) {
            gates.add(experience);
        }
        GateResult language = languageGate(requirements, evidence);
        if (language != null) {
            gates.add(language);
        }
        return gates;
    }

    private GateResult cityGate(JobEntity job, UserEntity user, UserProfileEntity profile) {
        String jobCity = CitySupport.cityOf(job == null ? null : job.city);
        if (jobCity.isEmpty()) {
            return null;
        }
        List<String> targets = profile == null ? List.of() : readStringList(profile.targetCities);
        if (!targets.isEmpty()) {
            for (String target : targets) {
                String normalized = CitySupport.cityOf(target);
                if (!normalized.isEmpty()
                        && (jobCity.contains(normalized) || normalized.contains(jobCity))) {
                    return new GateResult("城市", "MET",
                            "画像目标城市「" + target + "」覆盖 JD 城市「" + job.city + "」",
                            null, null, null);
                }
            }
            return new GateResult("城市", "FAIL",
                    "JD 城市「" + job.city + "」不在画像目标城市「" + String.join("、", targets) + "」内",
                    null, null, null);
        }
        String userCity = CitySupport.cityOf(user == null ? null : user.city);
        if (userCity.isEmpty()) {
            return new GateResult("城市", "NEAR", "JD 城市为「" + job.city
                    + "」；你的资料还没有城市，去「我的 → 完善资料」补充后会更准确", null, null, null);
        }
        if (jobCity.contains(userCity) || userCity.contains(jobCity)) {
            return new GateResult("城市", "MET", "JD 城市「" + job.city + "」与资料城市「" + user.city + "」一致",
                    null, null, null);
        }
        return new GateResult("城市", "FAIL", "JD 城市「" + job.city + "」与资料城市「" + user.city + "」不一致",
                null, null, null);
    }

    /** 画像枚举转学历档位，与 JD 文本解析使用同一套 1-4 级。 */
    private int degreeLevelOfProfile(String degree) {
        return switch (degree) {
            case "ASSOCIATE" -> 1;
            case "BACHELOR" -> 2;
            case "MASTER" -> 3;
            case "DOCTOR" -> 4;
            default -> 0;
        };
    }

    private String degreeTextOfProfile(String degree) {
        return switch (degree) {
            case "ASSOCIATE" -> "大专";
            case "BACHELOR" -> "本科";
            case "MASTER" -> "硕士";
            case "DOCTOR" -> "博士";
            default -> "未填写";
        };
    }

    private List<String> readStringList(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<List<String>>() {
            });
        } catch (JsonProcessingException ex) {
            return List.of();
        }
    }

    private GateResult educationGate(List<RequirementEntity> requirements, List<EvidenceItem> evidence,
            UserProfileEntity profile) {
        // 只有权重 >= 2 的学历要求才进入硬门槛；「硕士优先」这类 weight=1 的要求
        // 不能被当成必须项，否则本科候选人会被误杀。
        RequirementEntity requirement = MatchTextRules.pickHardEducationRequirement(
                requirements, matchRuleProperties.getEducationWords());
        if (requirement == null) {
            return null;
        }
        int required = MatchTextRules.requiredDegreeLevel(requirement.content);
        if (required == 0) {
            return null;
        }

        // 画像学历优先；没有填写时再退回能力库证据里的学历关键词。
        if (profile != null && profile.highestDegree != null) {
            int level = degreeLevelOfProfile(profile.highestDegree);
            String label = degreeTextOfProfile(profile.highestDegree);
            if (level >= required) {
                return new GateResult("学历", "MET",
                        "画像学历「" + label + "」满足「" + safe(requirement.content) + "」",
                        requirement.id, null, null);
            }
            if (level == required - 1) {
                return new GateResult("学历", "NEAR",
                        "画像学历「" + label + "」比要求低一档，建议确认是否接受",
                        requirement.id, null, null);
            }
            return new GateResult("学历", "FAIL",
                    "画像学历「" + label + "」未达到「" + safe(requirement.content) + "」",
                    requirement.id, null, null);
        }

        DegreeEvidence hit = highestDegree(evidence);
        String label = "学历";
        if (hit == null) {
            return new GateResult(label, "NEAR", "JD 要求「" + safe(requirement.content)
                    + "」；能力库未填写学历，需要人工确认", requirement.id, null, null);
        }
        if (hit.level() >= required) {
            return new GateResult(label, "MET", "能力库证据满足「" + safe(requirement.content) + "」",
                    requirement.id, hit.item().id(), hit.item().title());
        }
        if (hit.level() == required - 1) {
            return new GateResult(label, "NEAR", "学历比要求低一档，建议确认是否接受",
                    requirement.id, hit.item().id(), hit.item().title());
        }
        return new GateResult(label, "FAIL", "学历未达到「" + safe(requirement.content) + "」",
                requirement.id, hit.item().id(), hit.item().title());
    }

    private GateResult experienceGate(List<RequirementEntity> requirements, List<EvidenceItem> evidence,
            UserProfileEntity profile) {
        RequirementEntity target = null;
        BigDecimal requiredYears = null;
        for (RequirementEntity requirement : requirements) {
            if (RequirementSupport.isPreferred(requirement.content)) {
                continue;
            }
            BigDecimal years = MatchTextRules.requiredYears(requirement.content);
            if (years != null && years.signum() > 0
                    && (requiredYears == null || years.compareTo(requiredYears) > 0)) {
                target = requirement;
                requiredYears = years;
            }
        }
        if (target == null || requiredYears == null) {
            return null;
        }

        // 画像经验年限优先，避免从能力条目文本里猜。
        if (profile != null && profile.yearsExperience != null) {
            BigDecimal years = profile.yearsExperience;
            BigDecimal gap = requiredYears.subtract(years);
            if (gap.compareTo(BigDecimal.ZERO) <= 0) {
                return new GateResult("经验", "MET", "画像经验 " + years + " 年，满足要求",
                        target.id, null, null);
            }
            if (gap.compareTo(BigDecimal.valueOf(matchRuleProperties.getExperienceNearYears())) <= 0) {
                return new GateResult("经验", "NEAR", "要求 " + requiredYears + " 年，画像经验 "
                        + years + " 年，接近门槛", target.id, null, null);
            }
            return new GateResult("经验", "FAIL", "要求 " + requiredYears + " 年，画像经验 "
                    + years + " 年，差距较大", target.id, null, null);
        }

        YearEvidence hit = highestYears(evidence);
        String label = "经验";
        if (hit == null) {
            return new GateResult(label, "NEAR", "JD 要求 " + requiredYears + " 年经验；"
                    + "能力库未填写工作年限，需要人工确认", target.id, null, null);
        }
        BigDecimal gap = requiredYears.subtract(hit.years());
        if (gap.compareTo(BigDecimal.ZERO) <= 0) {
            return new GateResult(label, "MET", "能力库证据显示 " + hit.years() + " 年经验，满足要求",
                    target.id, hit.item().id(), hit.item().title());
        }
        if (gap.compareTo(BigDecimal.valueOf(matchRuleProperties.getExperienceNearYears())) <= 0) {
            return new GateResult(label, "NEAR", "要求 " + requiredYears + " 年，现有证据 "
                    + hit.years() + " 年，接近门槛", target.id, hit.item().id(), hit.item().title());
        }
        return new GateResult(label, "FAIL", "要求 " + requiredYears + " 年，现有证据 "
                + hit.years() + " 年，差距较大", target.id, hit.item().id(), hit.item().title());
    }

    /**
     * 偏好门槛：薪资、岗位族、职级。它们参与 25% 的偏好分，但不触发硬门槛封顶。
     * 画像没填目标岗位族时，使用投递次数最多的岗位族作为行为偏好。
     */
    private List<GateResult> evaluatePreferences(JobEntity job, UserProfileEntity profile, long userId) {
        List<GateResult> gates = new ArrayList<>();
        if (profile == null) {
            return gates;
        }

        SalaryParser.Range jobSalary = SalaryParser.parse(job.salaryRange);
        SalaryParser.Range expectedSalary = SalaryParser.parse(profile.expectedSalary);
        if (jobSalary != null && expectedSalary != null) {
            gates.add(salaryGate(job, jobSalary, expectedSalary));
        }

        List<String> targets = readStringList(profile.targetFamilies);
        String source = "画像";
        if (targets.isEmpty()) {
            List<Map<String, Object>> topFamilies = profileMapper.topAppliedFamilies(userId);
            if (!topFamilies.isEmpty() && toLong(topFamilies.get(0).get("count"))
                    >= matchRuleProperties.getBehaviorPreferenceMinApplications()) {
                String family = String.valueOf(topFamilies.get(0).get("family"));
                targets = List.of(familySupport.textOf(family));
                source = "投递行为";
            }
        }
        if (!targets.isEmpty() && job.jobFamily != null && !job.jobFamily.isBlank()) {
            if (familySupport.matches(job.jobFamily, targets)) {
                gates.add(new GateResult("岗位族", "MET",
                        "JD 岗位族「" + familySupport.textOf(job.jobFamily) + "」命中" + source
                                + "目标「" + String.join("、", targets) + "」",
                        null, null, null));
            } else if ("OTHER".equals(job.jobFamily)) {
                gates.add(new GateResult("岗位族", "NEAR",
                        "JD 岗位族未能识别；" + source + "目标为「" + String.join("、", targets) + "」",
                        null, null, null));
            } else {
                gates.add(new GateResult("岗位族", "FAIL",
                        "JD 岗位族「" + familySupport.textOf(job.jobFamily) + "」不在" + source
                                + "目标「" + String.join("、", targets) + "」内",
                        null, null, null));
            }
        }

        String jobSeniority = inferSeniority(job.title);
        if (jobSeniority != null && profile.seniority != null) {
            int diff = Math.abs(seniorityLevel(profile.seniority) - seniorityLevel(jobSeniority));
            String jobText = seniorityText(jobSeniority);
            String userText = seniorityText(profile.seniority);
            if (diff == 0) {
                gates.add(new GateResult("职级", "MET",
                        "JD 职级「" + jobText + "」与画像职级「" + userText + "」一致",
                        null, null, null));
            } else if (diff == 1) {
                gates.add(new GateResult("职级", "NEAR",
                        "JD 职级「" + jobText + "」与画像职级「" + userText + "」相差一档",
                        null, null, null));
            } else {
                gates.add(new GateResult("职级", "FAIL",
                        "JD 职级「" + jobText + "」与画像职级「" + userText + "」相差较大",
                        null, null, null));
            }
        }
        return gates;
    }

    private GateResult salaryGate(JobEntity job, SalaryParser.Range jobSalary, SalaryParser.Range expected) {
        double overlapMin = Math.max(jobSalary.min(), expected.min());
        double overlapMax = Math.min(jobSalary.max(), expected.max());
        String note = "JD 薪资「" + safe(job.salaryRange) + "」，画像期望「" + safe(expected.text()) + "」";
        if (overlapMin <= overlapMax) {
            return new GateResult("薪资", "MET", note + "，存在重叠", null, null, null);
        }
        if (expected.min() > jobSalary.max()) {
            double gap = expected.min() - jobSalary.max();
            double tolerance = Math.max(matchRuleProperties.getSalaryToleranceMinK(),
                    jobSalary.max() * matchRuleProperties.getSalaryToleranceRatio());
            return new GateResult("薪资", gap <= tolerance ? "NEAR" : "FAIL",
                    note + "，期望高于 JD 上限约 " + Math.round(gap) + "K", null, null, null);
        }
        double gap = jobSalary.min() - expected.max();
        double tolerance = Math.max(matchRuleProperties.getSalaryToleranceMinK(),
                jobSalary.min() * matchRuleProperties.getSalaryToleranceRatio());
        return new GateResult("薪资", gap <= tolerance ? "NEAR" : "FAIL",
                note + "，JD 下限高于期望约 " + Math.round(gap) + "K", null, null, null);
    }

    /** 把「20-35K」「20-40万」统一折算成月薪 K。 */

    private String inferSeniority(String title) {
        if (title == null) {
            return null;
        }
        String lower = title.toLowerCase(Locale.ROOT);
        if (lower.matches(".*(负责人|主管|总监|架构|专家|lead).*")) {
            return "LEAD";
        }
        if (lower.matches(".*(资深|高级|senior).*")) {
            return "SENIOR";
        }
        if (lower.matches(".*(应届|实习|助理|初级|junior).*")) {
            return "JUNIOR";
        }
        return null;
    }

    private int seniorityLevel(String seniority) {
        return switch (seniority) {
            case "JUNIOR" -> 1;
            case "MID" -> 2;
            case "SENIOR" -> 3;
            case "LEAD" -> 4;
            default -> 0;
        };
    }

    private String seniorityText(String seniority) {
        return switch (seniority) {
            case "JUNIOR" -> "初级";
            case "MID" -> "中级";
            case "SENIOR" -> "高级";
            case "LEAD" -> "负责人";
            default -> "未填写";
        };
    }

    private long toLong(Object value) {
        return value instanceof Number number ? number.longValue() : 0L;
    }

    private GateResult languageGate(List<RequirementEntity> requirements, List<EvidenceItem> evidence) {
        RequirementEntity requirement = requirements.stream()
                .filter(item -> !RequirementSupport.isPreferred(item.content))
                .filter(item -> containsAny(item.content, matchRuleProperties.getLanguageWords()))
                .findFirst().orElse(null);
        if (requirement == null) {
            return null;
        }
        EvidenceItem hit = evidence.stream()
                .filter(item -> containsAny(item.searchText(), matchRuleProperties.getLanguageWords()))
                .findFirst().orElse(null);
        if (hit == null) {
            return new GateResult("语言", "NEAR", "JD 提出语言要求「" + safe(requirement.content)
                    + "」；能力库未找到语言证据，需要人工确认", requirement.id, null, null);
        }
        return new GateResult("语言", "MET", "能力库证据包含语言相关描述",
                requirement.id, hit.id(), hit.title());
    }

    /**
     * 单条要求判断：硬门槛优先；其余要求通过能力字典匹配简历证据。
     */
    private RequirementResult judgeRequirement(RequirementEntity requirement, List<GateResult> gates,
            CapabilityMatchEngine.RequirementMatch capabilityMatch) {
        GateResult gate = gateFor(requirement, gates);
        if (gate != null) {
            // 硬门槛的“接近”在覆盖度里对应“部分覆盖”，不能直接写 NEAR。
            String coverageJudgement = switch (gate.judgement()) {
                case "MET" -> "MET";
                case "NEAR" -> "PARTIAL";
                default -> "MISSING";
            };
            return new RequirementResult(requirement.id, safe(requirement.content), safeType(requirement.reqType),
                    weightOf(requirement), coverageJudgement, gate.evidenceItemId(), gate.evidenceTitle(),
                    gate.note());
        }

        if (capabilityMatch == null || !capabilityMatch.mapped()) {
            return new RequirementResult(requirement.id, safe(requirement.content), safeType(requirement.reqType),
                    weightOf(requirement), "UNKNOWN", null, null,
                    "未能把这条要求映射到能力字典，需要人工确认");
        }

        String judgement;
        if (capabilityMatch.ratio() >= matchRuleProperties.getMetThreshold()) {
            judgement = "MET";
        } else if (capabilityMatch.ratio() > 0) {
            judgement = "PARTIAL";
        } else {
            judgement = "MISSING";
        }
        return new RequirementResult(requirement.id, safe(requirement.content), safeType(requirement.reqType),
                weightOf(requirement), judgement, capabilityMatch.evidenceItemId(),
                capabilityMatch.evidenceTitle(), capabilityReason(judgement, capabilityMatch));
    }

    private GateResult gateFor(RequirementEntity requirement, List<GateResult> gates) {
        if (requirement.id == null) {
            return null;
        }
        for (GateResult gate : gates) {
            if (requirement.id.equals(gate.requirementId())) {
                return gate;
            }
        }
        return null;
    }

    private String capabilityReason(String judgement, CapabilityMatchEngine.RequirementMatch match) {
        if ("MET".equals(judgement)) {
            return (match.alternative() ? "满足任一能力：" : "命中能力：")
                    + join(match.matchedNames()) + evidenceSuffix(match);
        }
        if ("PARTIAL".equals(judgement)) {
            return "命中能力：" + join(match.matchedNames()) + "，还缺：" + join(match.missingNames())
                    + evidenceSuffix(match);
        }
        if ("MISSING".equals(judgement)) {
            return (match.alternative() ? "能力库中没有找到任一匹配能力：" : "能力库中没有找到「")
                    + join(match.requiredNames()) + (match.alternative() ? "" : "」的证据");
        }
        return "未能把这条要求映射到能力字典，需要人工确认";
    }

    private String evidenceSuffix(CapabilityMatchEngine.RequirementMatch match) {
        return match.evidenceTitle() == null || match.evidenceTitle().isBlank()
                ? "" : "，引用能力「" + safe(match.evidenceTitle()) + "」";
    }

    private BigDecimal coverageFactor(String judgement) {
        return switch (judgement) {
            case "MET" -> BigDecimal.ONE;
            case "PARTIAL" -> BigDecimal.valueOf(matchRuleProperties.getPartialFactor());
            default -> BigDecimal.ZERO;
        };
    }

    private BigDecimal gateScore(List<GateResult> gates) {
        if (gates.isEmpty()) {
            return BigDecimal.ONE;
        }
        BigDecimal sum = BigDecimal.ZERO;
        for (GateResult gate : gates) {
            sum = sum.add(switch (gate.judgement()) {
                case "MET" -> BigDecimal.ONE;
                case "NEAR" -> BigDecimal.valueOf(matchRuleProperties.getGateNearFactor());
                default -> BigDecimal.ZERO;
            });
        }
        return sum.divide(BigDecimal.valueOf(gates.size()), 4, RoundingMode.HALF_UP);
    }

    private List<Map<String, Object>> itemsJson(List<RequirementResult> results) {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (RequirementResult result : results) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("requirement_id", idOf(result.requirementId()));
            row.put("content", result.content());
            row.put("req_type", result.reqType());
            row.put("soft", RequirementSupport.isSoft(result.content()));
            row.put("manual", false);
            row.put("weight", result.weight());
            row.put("judgement", result.judgement());
            row.put("evidence_item_id", result.evidenceItemId());
            row.put("evidence_title", result.evidenceTitle());
            row.put("reason", result.reason());
            rows.add(row);
        }
        return rows;
    }

    private List<MatchReportVO.GapItem> buildGaps(List<RequirementResult> results) {
        List<MatchReportVO.GapItem> gaps = new ArrayList<>();
        for (RequirementResult result : results) {
            String suggestion = switch (result.judgement()) {
                case "MISSING" -> "补充一条能直接证明这条要求的项目、实习或技能证据。";
                case "PARTIAL" -> "现有证据只覆盖了一部分，建议补充更直接的事例或量化结果。";
                case "UNKNOWN" -> "这条要求暂时无法自动判断，先人工确认是否具备。";
                default -> null;
            };
            if (suggestion != null) {
                gaps.add(new MatchReportVO.GapItem(idOf(result.requirementId()),
                        truncate(result.content(), 60), suggestion));
            }
        }
        return gaps;
    }

    private ObjectNode findRequirementItem(ArrayNode items, String requirementId) {
        String wanted = requirementId == null ? "" : requirementId.trim();
        for (JsonNode item : items) {
            if (item.isObject() && wanted.equals(item.path("requirement_id").asText())) {
                return (ObjectNode) item;
            }
        }
        return null;
    }

    private List<RequirementResult> resultsOf(ArrayNode items) {
        List<RequirementResult> results = new ArrayList<>();
        for (JsonNode item : items) {
            results.add(new RequirementResult(
                    parseLongOrNull(item.path("requirement_id").asText()),
                    item.path("content").asText(""),
                    item.path("req_type").asText("OTHER"),
                    item.path("weight").asInt(1),
                    item.path("judgement").asText("UNKNOWN"),
                    textOrNull(item, "evidence_item_id"),
                    textOrNull(item, "evidence_title"),
                    item.path("reason").asText("")));
        }
        return results;
    }

    private Long parseLongOrNull(String value) {
        try {
            return value == null || value.isBlank() ? null : Long.parseLong(value.trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private String manualReason(String judgement) {
        return switch (judgement) {
            case "MET" -> "由用户手动确认具备该要求";
            case "PARTIAL" -> "由用户手动确认部分具备该要求";
            case "MISSING" -> "由用户手动确认暂不具备该要求";
            default -> "由用户标记为待确认";
        };
    }

    /** 人工修正后沿用原报告的硬门槛分和封顶分，只重算覆盖度与总分。 */
    private Recalc recalc(List<RequirementResult> results, BigDecimal gateScore, Integer capScore) {
        BigDecimal totalWeight = BigDecimal.ZERO;
        BigDecimal weighted = BigDecimal.ZERO;
        for (RequirementResult result : results) {
            BigDecimal weight = BigDecimal.valueOf(result.weight());
            totalWeight = totalWeight.add(weight);
            weighted = weighted.add(weight.multiply(coverageFactor(result.judgement())));
        }
        BigDecimal ratio = totalWeight.signum() == 0 ? BigDecimal.ZERO
                : weighted.divide(totalWeight, 4, RoundingMode.HALF_UP);
        BigDecimal gate = gateScore == null ? BigDecimal.ONE : gateScore;
        BigDecimal raw = ratio.multiply(BigDecimal.valueOf(matchRuleProperties.getCoverageWeight()))
                .add(gate.multiply(BigDecimal.valueOf(matchRuleProperties.getGateWeight())));
        int rawScore = raw.setScale(0, RoundingMode.HALF_UP).intValue();
        int score = Math.min(rawScore, capScore == null ? 100 : capScore);
        boolean capped = capScore != null && rawScore > capScore;
        return new Recalc(weighted.setScale(3, RoundingMode.HALF_UP),
                totalWeight.setScale(3, RoundingMode.HALF_UP), ratio, rawScore, score, capped);
    }

    private record Recalc(BigDecimal weighted, BigDecimal totalWeight, BigDecimal ratio,
            int rawScore, int score, boolean capped) {
    }

    private record GateEvaluation(BigDecimal gateScore, Integer capScore, String capReason,
            List<GateResult> gates) {
    }

    private Map<String, Object> inputSnapshot(JobEntity job, ResumeVersionEntity version,
            List<EvidenceItem> evidence, List<GateResult> gates, UserProfileEntity profile) {
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("job_version", job.version == null ? 1 : job.version);
        snapshot.put("resume_version", Long.toString(version.id));
        snapshot.put("resume_item_ids", evidence.stream().map(EvidenceItem::id).toList());
        snapshot.put("gate_rules_version", matchRuleProperties.getVersion());
        snapshot.put("capability_alias_version", capabilityMatchEngine.aliasVersion());

        Map<String, Object> profileSnapshot = new LinkedHashMap<>();
        profileSnapshot.put("years_experience", profile == null ? null : profile.yearsExperience);
        profileSnapshot.put("highest_degree", profile == null ? null : profile.highestDegree);
        profileSnapshot.put("target_cities", profile == null ? List.of() : readStringList(profile.targetCities));
        // 薪资与目标岗位族也参与偏好分，必须进入快照，方便回溯当时的评分依据。
        profileSnapshot.put("expected_salary", profile == null ? null : profile.expectedSalary);
        profileSnapshot.put("target_families", profile == null ? List.of() : readStringList(profile.targetFamilies));
        profileSnapshot.put("seniority", profile == null ? null : profile.seniority);
        snapshot.put("profile", profileSnapshot);

        List<Map<String, String>> gateItems = new ArrayList<>();
        for (GateResult gate : gates) {
            Map<String, String> item = new LinkedHashMap<>();
            item.put("type", gate.type());
            item.put("judgement", gate.judgement());
            item.put("note", gate.note());
            gateItems.add(item);
        }
        snapshot.put("gate_items", gateItems);
        return snapshot;
    }

    private Map<String, Object> readProfile(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        return objectMapper.convertValue(node, new TypeReference<Map<String, Object>>() {
        });
    }

    private MatchReportVO toVO(MatchReportEntity report) {
        List<MatchReportVO.MatchItem> items = readList(report.items,
                new TypeReference<List<MatchReportVO.MatchItem>>() {
                });
        List<MatchReportVO.GapItem> gaps = readList(report.gaps,
                new TypeReference<List<MatchReportVO.GapItem>>() {
                });
        JsonNode input = readTree(report.inputSnapshot);
        MatchReportVO.InputSnapshot snapshot = input == null
                ? new MatchReportVO.InputSnapshot(1, null, List.of(),
                        matchRuleProperties.getVersion(), null)
                : new MatchReportVO.InputSnapshot(
                        input.path("job_version").asInt(1),
                        textOrNull(input, "resume_version"),
                        readStringArray(input.get("resume_item_ids")),
                        input.path("gate_rules_version").asText(matchRuleProperties.getVersion()),
                        readProfile(input.get("profile")));
        MatchReportVO.Gate gate = new MatchReportVO.Gate(report.gateScore,
                input == null ? List.of() : readGateItems(input.get("gate_items")));
        return new MatchReportVO(
                Long.toString(report.id),
                Long.toString(report.jobId),
                report.resumeVersionId == null ? null : Long.toString(report.resumeVersionId),
                report.resumeId == null ? null : Long.toString(report.resumeId),
                report.resumeName,
                report.resumeDeletedAt != null,
                report.resumeVersionName,
                report.score == null ? 0 : report.score,
                report.rawScore == null ? 0 : report.rawScore,
                Boolean.TRUE.equals(report.capped),
                report.capScore,
                report.capReason,
                new MatchReportVO.Coverage(report.coverageWeighted, report.coverageTotal, report.coverageRatio),
                gate,
                items,
                gaps,
                snapshot,
                report.engine,
                report.engineVersion,
                UserTime.toOffset(report.createdAt));
    }

    private List<MatchReportVO.GateItem> readGateItems(JsonNode node) {
        if (node == null || !node.isArray()) {
            return List.of();
        }
        List<MatchReportVO.GateItem> items = new ArrayList<>();
        for (JsonNode item : node) {
            items.add(new MatchReportVO.GateItem(
                    item.path("type").asText(""),
                    item.path("judgement").asText(""),
                    item.path("note").asText("")));
        }
        return items;
    }

    private <T> List<T> readList(String json, TypeReference<List<T>> type) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, type);
        } catch (JsonProcessingException ex) {
            return List.of();
        }
    }

    private JsonNode readTree(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readTree(json);
        } catch (JsonProcessingException ex) {
            return null;
        }
    }

    private List<String> readStringArray(JsonNode node) {
        if (node == null || !node.isArray()) {
            return List.of();
        }
        List<String> values = new ArrayList<>();
        for (JsonNode item : node) {
            if (!item.isNull()) {
                values.add(item.asText());
            }
        }
        return values;
    }

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "匹配报告序列化失败");
        }
    }

    private DegreeEvidence highestDegree(List<EvidenceItem> evidence) {
        int best = 0;
        EvidenceItem bestItem = null;
        for (EvidenceItem item : evidence) {
            int level = MatchTextRules.highestDegreeLevel(item.searchText());
            if (level > best) {
                best = level;
                bestItem = item;
            }
        }
        return best == 0 ? null : new DegreeEvidence(best, bestItem);
    }

    private YearEvidence highestYears(List<EvidenceItem> evidence) {
        BigDecimal best = null;
        EvidenceItem bestItem = null;
        for (EvidenceItem item : evidence) {
            BigDecimal years = MatchTextRules.requiredYears(item.searchText());
            if (years != null && years.signum() > 0
                    && (best == null || years.compareTo(best) > 0)) {
                best = years;
                bestItem = item;
            }
        }
        return best == null ? null : new YearEvidence(best, bestItem);
    }

    private boolean containsAny(String text, List<String> words) {
        String value = safe(text).toLowerCase(Locale.ROOT);
        for (String word : words) {
            if (value.contains(word.toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }

    /** 计分权重：软性/主观要求按最低权重 1 计算，其余沿用解析出的权重。 */
    private int weightOf(RequirementEntity requirement) {
        return RequirementSupport.scoringWeight(requirement.content, requirement.weight,
                matchRuleProperties.getSoftWeight());
    }

    private String safe(String value) {
        return value == null ? "" : value;
    }

    private String safeType(String value) {
        return value == null || value.isBlank() ? "OTHER" : value;
    }

    private String textOrNull(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? null : value.asText();
    }

    private String idOf(Long id) {
        return id == null ? null : Long.toString(id);
    }

    private String join(List<String> values) {
        return String.join("、", values);
    }

    private String truncate(String text, int max) {
        String value = safe(text);
        return value.length() <= max ? value : value.substring(0, max) + "…";
    }

    private long parseId(String value, String field) {
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException ex) {
            throw new BizException(ErrorCode.INVALID_PARAM, field + " 非法");
        }
    }

private record EvidenceItem(String id, String category, String title, String content, String metrics,
            List<String> skillTags, List<String> rawTags) {

        List<String> tags() {
            List<String> tags = new ArrayList<>(skillTags);
            tags.addAll(rawTags);
            return tags;
        }

        String searchText() {
            return (safe(title) + " " + safe(content) + " " + safe(metrics) + " "
                    + String.join(" ", tags())).toLowerCase(Locale.ROOT);
        }

        private String safe(String value) {
            return value == null ? "" : value;
        }
    }

    private record GateResult(String type, String judgement, String note, Long requirementId,
            String evidenceItemId, String evidenceTitle) {
    }

    private record RequirementResult(Long requirementId, String content, String reqType, int weight,
            String judgement, String evidenceItemId, String evidenceTitle, String reason) {
    }

    private record DegreeEvidence(int level, EvidenceItem item) {
    }

    private record YearEvidence(BigDecimal years, EvidenceItem item) {
    }

    /** 统一折算成月薪 K 的薪资区间。 */
}
