package com.offerdesk.service;

import com.offerdesk.common.api.BizException;
import com.offerdesk.common.api.ErrorCode;
import com.offerdesk.common.paging.CursorCodec;
import com.offerdesk.common.paging.CursorPage;
import com.offerdesk.common.web.RequestContext;
import com.offerdesk.dto.CreateApplicationRequest;
import com.offerdesk.dto.CreateJobRequest;
import com.offerdesk.dto.JobAbandonRequest;
import com.offerdesk.dto.JobStashRequest;
import com.offerdesk.dto.JobUpdateRequest;
import com.offerdesk.dto.ParseJobRequest;
import com.offerdesk.dto.RequirementOpsRequest;
import com.offerdesk.entity.JobEntity;
import com.offerdesk.entity.MatchReportEntity;
import com.offerdesk.entity.RequirementEntity;
import com.offerdesk.mapper.JobMapper;
import com.offerdesk.mapper.MatchReportMapper;
import com.offerdesk.mapper.RequirementMapper;
import com.offerdesk.vo.JobCreatedResponse;
import com.offerdesk.vo.JobDecisionResponse;
import com.offerdesk.vo.JobDetailVO;
import com.offerdesk.vo.JobSummary;
import com.offerdesk.vo.JobUpdateResponse;
import com.offerdesk.vo.MatchReportSummaryVO;
import com.offerdesk.vo.ParseStatusVO;
import com.offerdesk.vo.RequirementOpsResponse;
import com.offerdesk.vo.RequirementVO;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
/**
 * 岗位业务服务：录入、解析、详情、人工修正与要求项维护。
 */
@Service
public class JobService {

    private static final Logger log = LoggerFactory.getLogger(JobService.class);
    private static final ZoneId USER_ZONE = ZoneId.of("Asia/Shanghai");
    private static final int DEFAULT_PAGE_SIZE = 20;
    private static final int MAX_PAGE_SIZE = 100;
    private static final int REQUIREMENT_MAX_LENGTH = 512;
    private static final Set<String> PARSE_STATUSES = Set.of("PENDING", "PARSING", "PARSED", "FAILED");
    private static final Set<String> DECISIONS = Set.of("STASHED", "APPLIED", "ABANDONED");
    private static final Set<String> ABANDON_REASONS =
            Set.of("MISMATCH", "LOCATION", "SALARY", "CLOSED", "OTHER");

    private final JobMapper jobMapper;
    private final RequirementMapper requirementMapper;
    private final JobParseService parseService;
    private final AiJobParseService aiParseService;
    private final MatchReportMapper matchReportMapper;
    private final DesensitizeService desensitizeService;
    private final ApplicationService applicationService;
    private final TransactionTemplate transactionTemplate;
    /** 新建岗位时的默认解析引擎：RULE / AUTO / LLM，由 ANALYZER_MODE 配置。 */
    private final String analyzerMode;

    public JobService(JobMapper jobMapper, RequirementMapper requirementMapper, JobParseService parseService,
            AiJobParseService aiParseService, MatchReportMapper matchReportMapper,
            DesensitizeService desensitizeService, ApplicationService applicationService,
            PlatformTransactionManager transactionManager,
            @Value("${offerdesk.analyzer.mode:RULE}") String analyzerMode) {
        this.jobMapper = jobMapper;
        this.requirementMapper = requirementMapper;
        this.parseService = parseService;
        this.aiParseService = aiParseService;
        this.matchReportMapper = matchReportMapper;
        this.desensitizeService = desensitizeService;
        this.applicationService = applicationService;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.analyzerMode = analyzerMode;
    }

    /**
     * 导入岗位：先做去重校验，再保存原文与来源，最后同步跑一次规则解析。
     * DB 写入放在短事务里，AI/规则解析不占用数据库连接。
     */
    public JobCreatedResponse create(CreateJobRequest request) {
        long userId = RequestContext.requireUserId();
        String dedupeHash = sha1Hex(normalize(request.jdRaw()));
        Long duplicateId = jobMapper.findDuplicateId(userId, dedupeHash);
        if (duplicateId != null) {
            throw new BizException(ErrorCode.DUPLICATE_RESOURCE, "检测到重复岗位", Map.of(
                    "duplicate_token", duplicateToken(duplicateId, dedupeHash),
                    "draft_job_id", Long.toString(duplicateId)));
        }

        JobEntity job = new JobEntity();
        job.userId = userId;
        job.channel = request.channel() == null || request.channel().isBlank() ? "OTHER" : request.channel();
        job.sourceUrl = blankToNull(request.sourceUrl());
        job.jdRaw = request.jdRaw();
        job.dedupeHash = dedupeHash;
        job.title = titleFrom(request.titleHint(), request.jdRaw());
        String initialDecision = normalizeInitialDecision(request.decision());
        String sourceType = request.sourceType() == null || request.sourceType().isBlank()
                ? "TEXT" : request.sourceType();
        transactionTemplate.executeWithoutResult(status -> {
            jobMapper.insert(job);
            jobMapper.insertSource(userId, job.id, sourceType, job.sourceUrl, job.jdRaw,
                    sha256Hex(request.jdRaw()));
        });

        String status = parseInternal(userId, job.id, normalizeParseEngine(analyzerMode));

        // 用户在导入时选择“已投岗”时，同步创建投递记录、状态事件和跟进任务。
        if ("APPLIED".equals(initialDecision)) {
            try {
                applicationService.create(new CreateApplicationRequest(
                        Long.toString(job.id), job.channel, OffsetDateTime.now(ZoneOffset.UTC), null, null));
            } catch (Exception ex) {
                // 岗位已保存，投递记录创建失败时仍保留岗位；用户可在详情页手动记录投递。
                log.error("create initial application failed, job_id={}", job.id, ex);
            }
        } else if ("ABANDONED".equals(initialDecision)) {
            String reason = request.abandonReason() == null ? "OTHER" : request.abandonReason();
            if (jobMapper.markAbandoned(userId, job.id, reason, null) == 0) {
                log.warn("mark imported job abandoned failed, job_id={}", job.id);
            }
        }
        JobEntity parsed = jobMapper.findById(userId, job.id);
        LocalDateTime createdAt = jobMapper.findCreatedAt(job.id);
        return new JobCreatedResponse(
                Long.toString(job.id),
                parsed == null ? status : parsed.parseStatus,
                createdAt,
                parsed == null || parsed.version == null ? 1 : parsed.version);
    }

    /**
     * 岗位列表：关键词、解析状态、决策、岗位族筛选 + 游标分页。
     */
    public CursorPage<JobSummary> list(String q, String parseStatus, String decision,
            Boolean hasApplication, Boolean archived, String jobFamily, Integer limit, String cursor) {
        long userId = RequestContext.requireUserId();
        String statusFilter = blankToNull(parseStatus);
        if (statusFilter != null && !PARSE_STATUSES.contains(statusFilter)) {
            throw new BizException(ErrorCode.INVALID_PARAM, "parse_status 非法");
        }
        String decisionFilter = blankToNull(decision);
        if (decisionFilter != null && !DECISIONS.contains(decisionFilter)) {
            throw new BizException(ErrorCode.INVALID_PARAM, "decision 非法");
        }
        int pageSize = limit == null ? DEFAULT_PAGE_SIZE : limit;
        if (pageSize < 1 || pageSize > MAX_PAGE_SIZE) {
            throw new BizException(ErrorCode.INVALID_PARAM, "limit 必须在 1 到 100 之间");
        }

        CursorCodec.Cursor decoded = CursorCodec.decode(cursor);
        LocalDateTime cursorCreatedAt = null;
        Long cursorId = null;
        if (decoded != null) {
            try {
                cursorCreatedAt = LocalDateTime.parse(decoded.createdAt());
            } catch (DateTimeParseException ex) {
                throw new BizException(ErrorCode.INVALID_PARAM, "cursor 非法");
            }
            cursorId = decoded.id();
        }

        List<JobEntity> rows = jobMapper.list(userId, blankToNull(q), statusFilter, decisionFilter,
                hasApplication, archived, blankToNull(jobFamily), cursorCreatedAt, cursorId, pageSize + 1);
        boolean hasMore = rows.size() > pageSize;
        if (hasMore) {
            rows = rows.subList(0, pageSize);
        }
        String nextCursor = null;
        if (hasMore && !rows.isEmpty()) {
            JobEntity last = rows.get(rows.size() - 1);
            nextCursor = CursorCodec.encode(last.createdAt.toString(), last.id);
        }
        List<JobSummary> items = rows.stream().map(this::toSummary).toList();
        return CursorPage.of(items, nextCursor);
    }

    /**
     * 岗位详情：解析后的字段、要求项和保留的 JD 原文。
     */
    public JobDetailVO detail(long jobId) {
        long userId = RequestContext.requireUserId();
        JobEntity job = requireJob(userId, jobId);
        List<RequirementVO> requirements = requirementMapper.listByJob(userId, jobId).stream()
                .map(this::toRequirementVO)
                .toList();
        MatchReportEntity latestReport = matchReportMapper.findLatestByJob(userId, jobId);
        return new JobDetailVO(
                Long.toString(job.id),
                job.company,
                job.title,
                job.city,
                job.salaryRange,
                job.jobFamily,
                job.parseStatus,
                job.decision,
                job.matchScore,
                job.applicationId == null ? null : Long.toString(job.applicationId),
                job.updatedAt,
                job.jdRaw,
                toOffsetDateTime(job.deadline),
                requirements,
                List.of(),
                latestReport == null ? null : toReportSummary(latestReport),
                job.version == null ? 1 : job.version,
                job.avgConfidence);
    }

    private MatchReportSummaryVO toReportSummary(MatchReportEntity report) {
        return new MatchReportSummaryVO(
                Long.toString(report.id),
                report.score == null ? 0 : report.score,
                report.rawScore == null ? 0 : report.rawScore,
                Boolean.TRUE.equals(report.capped),
                report.capScore,
                report.capReason,
                toOffsetDateTime(report.createdAt));
    }

    /**
     * 暂存岗位：新建岗位本来就是暂存，这里主要用于补写暂存备注，重复调用幂等。
     * 已投递或已放弃的岗位不能暂存。
     */
    @Transactional
    public JobDecisionResponse stash(long jobId, JobStashRequest request) {
        long userId = RequestContext.requireUserId();
        JobEntity job = requireJob(userId, jobId);
        if ("APPLIED".equals(job.decision) || "ABANDONED".equals(job.decision)
                || jobMapper.countApplications(userId, jobId) > 0) {
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION, "已投递或已放弃的岗位不能暂存");
        }
        String note = request == null ? null : blankToNull(request.note());
        if (jobMapper.markStashed(userId, jobId, note) == 0) {
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION, "当前状态不能暂存");
        }
        return toDecision(requireJob(userId, jobId));
    }

    /**
     * 放弃岗位：如果还有进行中的投递，先撤销投递，再归档岗位。
     * 同一个事务内完成，避免出现岗位已放弃但投递仍在进行中的中间状态。
     */
    @Transactional
    public JobDecisionResponse abandon(long jobId, JobAbandonRequest request) {
        long userId = RequestContext.requireUserId();
        JobEntity job = requireJob(userId, jobId);
        String reason = request.reason().trim().toUpperCase(Locale.ROOT);
        if (!ABANDON_REASONS.contains(reason)) {
            throw new BizException(ErrorCode.INVALID_PARAM, "reason 非法");
        }
        if ("ABANDONED".equals(job.decision)) {
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION, "岗位已经放弃");
        }
        String note = blankToNull(request.note());
        if (jobMapper.countApplications(userId, jobId) > 0) {
            applicationService.withdrawForJob(jobId, reason, note);
        }
        if (jobMapper.markAbandoned(userId, jobId, reason, note) == 0) {
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION, "当前状态不能放弃");
        }
        return toDecision(requireJob(userId, jobId));
    }

    private JobDecisionResponse toDecision(JobEntity job) {
        return new JobDecisionResponse(
                Long.toString(job.id),
                job.decision,
                toOffsetDateTime(job.stashAt),
                job.decisionNote);
    }

    /**
     * 重新解析。默认已解析成功则直接返回；force=true 时强制重跑。
     */
    public ParseStatusVO parseJob(long jobId, ParseJobRequest request) {
        long userId = RequestContext.requireUserId();
        JobEntity job = requireJob(userId, jobId);
        boolean force = request != null && Boolean.TRUE.equals(request.force());
        if (!force && "PARSED".equals(job.parseStatus)) {
            return new ParseStatusVO(null, "PARSED", 100, "DONE", 0);
        }
        String engine = normalizeParseEngine(request == null ? null : request.engine());
        // 明确指定 LLM 但没配置密钥时直接报错，避免用户以为已经走了 AI。
        if ("LLM".equals(engine) && !aiParseService.available()) {
            throw new BizException(ErrorCode.MODEL_UNAVAILABLE,
                    "AI 未启用，请先配置 AI_API_KEY，或改用规则解析");
        }
        String status = parseInternal(userId, jobId, engine);
        boolean parsed = "PARSED".equals(status);
        return new ParseStatusVO(null, status, parsed ? 100 : 0, parsed ? "DONE" : "FAILED", 0);
    }

    /**
     * 解析状态查询，当前同步解析，返回 PARSED / FAILED 等终态。
     */
    public ParseStatusVO parseStatus(long jobId) {
        long userId = RequestContext.requireUserId();
        JobEntity job = requireJob(userId, jobId);
        String stage = switch (job.parseStatus == null ? "PENDING" : job.parseStatus) {
            case "PARSED" -> "DONE";
            case "FAILED" -> "FAILED";
            case "PARSING" -> "PARSING";
            default -> "WAITING";
        };
        int progress = job.parseProgress == null ? ("PARSED".equals(job.parseStatus) ? 100 : 0) : job.parseProgress;
        return new ParseStatusVO(null, job.parseStatus, progress, stage, 0);
    }

    /**
     * 人工修正岗位字段：version 做乐观锁，只把真正变化的字段写回数据库。
     */
    @Transactional
    public JobUpdateResponse update(long jobId, JobUpdateRequest request) {
        long userId = RequestContext.requireUserId();
        JobEntity job = requireJob(userId, jobId);
        if (request.version() == null || request.version().intValue() != job.version) {
            throw new BizException(ErrorCode.VERSION_CONFLICT);
        }

        String company = normalizeOptional(request.company());
        String title = normalizeOptional(request.title());
        String city = normalizeOptional(request.city());
        String salaryRange = normalizeOptional(request.salaryRange());
        String jobFamily = normalizeOptional(request.jobFamily());
        LocalDateTime deadline = toUtc(request.deadline());

        List<String> changed = new ArrayList<>();
        if (company != null && !company.equals(nullToEmpty(job.company))) changed.add("company");
        if (title != null && !title.equals(nullToEmpty(job.title))) changed.add("title");
        if (city != null && !city.equals(nullToEmpty(job.city))) changed.add("city");
        if (salaryRange != null && !salaryRange.equals(nullToEmpty(job.salaryRange))) {
            changed.add("salary_range");
        }
        if (jobFamily != null && !jobFamily.equals(nullToEmpty(job.jobFamily))) changed.add("job_family");
        if (request.deadline() != null && !toUtc(request.deadline()).equals(job.deadline)) changed.add("deadline");

        if (changed.isEmpty()) {
            return new JobUpdateResponse(Long.toString(jobId), job.version, List.of());
        }

        int updated = jobMapper.updateManualFields(userId, jobId, company, title, city, salaryRange,
                request.deadline() == null ? null : deadline, jobFamily, job.version);
        if (updated == 0) {
            throw new BizException(ErrorCode.VERSION_CONFLICT);
        }
        return new JobUpdateResponse(Long.toString(jobId), job.version + 1, changed);
    }

    /**
     * 要求项批量操作：ADD / UPDATE / DELETE / SPLIT / MERGE，
     * 每次操作都会推进岗位 version，避免并发覆盖。
     */
    @Transactional
    public RequirementOpsResponse updateRequirements(long jobId, RequirementOpsRequest request) {
        long userId = RequestContext.requireUserId();
        JobEntity job = requireJob(userId, jobId);
        if (request.version() == null || request.version().intValue() != job.version) {
            throw new BizException(ErrorCode.VERSION_CONFLICT);
        }

        int sortNo = requirementMapper.maxSortNo(userId, jobId);
        for (RequirementOpsRequest.RequirementOp op : request.ops()) {
            String action = op.op() == null ? "" : op.op().trim().toUpperCase(Locale.ROOT);
            switch (action) {
                case "ADD" -> {
                    String content = requireContent(op.content());
                    sortNo = insertRequirement(userId, jobId, content, sortNo + 1);
                }
                case "UPDATE" -> {
                    long id = parseId(op.id(), "id");
                    requireRequirement(userId, jobId, id);
                    String content = requireContent(op.content());
                    requirementMapper.updateContentAndMeta(userId, jobId, id, content,
                            parseService.classifyRequirement(content), parseService.weightOf(content));
                }
                case "DELETE" -> {
                    long id = parseId(op.id(), "id");
                    requireRequirement(userId, jobId, id);
                    requirementMapper.deleteById(userId, jobId, id);
                }
                case "SPLIT" -> sortNo = splitRequirement(userId, jobId, op, sortNo);
                case "MERGE" -> sortNo = mergeRequirements(userId, jobId, op, sortNo);
                default -> throw new BizException(ErrorCode.INVALID_PARAM, "op 非法：" + action);
            }
        }

        if (jobMapper.touchVersion(userId, jobId, request.version()) == 0) {
            throw new BizException(ErrorCode.VERSION_CONFLICT);
        }
        return new RequirementOpsResponse(job.version + 1, requirementMapper.countByJob(userId, jobId), 0);
    }

    private int splitRequirement(long userId, long jobId, RequirementOpsRequest.RequirementOp op, int sortNo) {
        long id = parseId(op.id(), "id");
        RequirementEntity existing = requireRequirement(userId, jobId, id);
        String base = op.content() == null || op.content().isBlank() ? existing.content : op.content().trim();
        List<String> parts = splitParts(base);
        if (parts.size() < 2) {
            String content = requireContent(base);
            requirementMapper.updateContentAndMeta(userId, jobId, id, content,
                    parseService.classifyRequirement(content), parseService.weightOf(content));
            return sortNo;
        }
        requirementMapper.deleteById(userId, jobId, id);
        int current = sortNo;
        for (String part : parts) {
            current = insertRequirement(userId, jobId, requireContent(part), current + 1);
        }
        return current;
    }

    private int mergeRequirements(long userId, long jobId, RequirementOpsRequest.RequirementOp op, int sortNo) {
        List<String> rawIds = op.mergeIds();
        if (rawIds == null || rawIds.size() < 2) {
            throw new BizException(ErrorCode.INVALID_PARAM, "merge_ids 至少需要 2 项");
        }
        Set<Long> ids = new LinkedHashSet<>();
        for (String rawId : rawIds) {
            ids.add(parseId(rawId, "merge_ids"));
        }
        List<RequirementEntity> items = new ArrayList<>();
        for (Long id : ids) {
            items.add(requireRequirement(userId, jobId, id));
        }
        String merged = op.content() == null || op.content().isBlank()
                ? items.stream().map(item -> item.content).reduce((a, b) -> a + "；" + b).orElse("")
                : op.content().trim();
        merged = truncate(requireContent(merged), REQUIREMENT_MAX_LENGTH);
        for (Long id : ids) {
            requirementMapper.deleteById(userId, jobId, id);
        }
        return insertRequirement(userId, jobId, merged, sortNo + 1);
    }

    private int insertRequirement(long userId, long jobId, String content, int sortNo) {
        RequirementEntity requirement = new RequirementEntity();
        requirement.userId = userId;
        requirement.jobId = jobId;
        requirement.content = truncate(content, REQUIREMENT_MAX_LENGTH);
        requirement.reqType = parseService.classifyRequirement(content);
        requirement.weight = parseService.weightOf(content);
        requirement.sortNo = sortNo;
        requirementMapper.insertOne(requirement);
        return sortNo;
    }

    private List<String> splitParts(String text) {
        List<String> parts = new ArrayList<>();
        for (String part : text.split("[；;、,，]")) {
            String cleaned = part.trim();
            if (cleaned.length() >= 4) {
                parts.add(cleaned);
            }
        }
        return parts;
    }

    /**
     * 解析入口：AUTO 在 AI 可用时优先 AI，LLM 明确走 AI，RULE 只用规则。
     * AI 调用失败时回退规则并记录实际引擎，避免岗位停留在不可用状态。
     */
    private String parseInternal(long userId, long jobId, String engine) {
        JobEntity job = jobMapper.findById(userId, jobId);
        if (job == null) {
            return "FAILED";
        }
        String requested = normalizeParseEngine(engine);
        try {
            // 外部模型调用放在事务外，避免慢请求长期占用数据库连接。
            String parseText = desensitizeService.maskForUser(userId,
                    job.jdRaw == null ? "" : job.jdRaw);
            String actualEngine = "RULE";
            JobParseService.ParseResult result = null;
            if (!"RULE".equals(requested) && aiParseService.available()) {
                try {
                    result = aiParseService.parse(parseText, job.title);
                    actualEngine = "LLM";
                } catch (AiUnavailableException ex) {
                    // 模型超时或输出不合法时降级，不阻断岗位录入。
                    log.warn("ai parse fallback to rule, job_id={}, reason={}", jobId, ex.getMessage());
                }
            } else if ("LLM".equals(requested)) {
                log.warn("ai parse requested but unavailable, fallback to rule, job_id={}", jobId);
            }
            if (result == null) {
                result = parseService.parse(parseText, job.title);
            }
            String resolvedEngine = actualEngine;
            JobParseService.ParseResult resolved = result;
            transactionTemplate.executeWithoutResult(status -> applyParseResult(userId, jobId, resolved,
                    resolvedEngine));
            return "PARSED";
        } catch (Exception ex) {
            log.error("parse job failed, user_id={}, job_id={}", userId, jobId, ex);
            try {
                jobMapper.markParseFailed(userId, jobId, requested);
            } catch (Exception markEx) {
                log.warn("mark parse failed error, job_id={}", jobId, markEx);
            }
            return "FAILED";
        }
    }

    /** 只把解析结果落库的部分放进短事务。 */
    private void applyParseResult(long userId, long jobId, JobParseService.ParseResult result, String engine) {
        jobMapper.updateParsedFields(userId, jobId, result.company(), result.title(), result.city(),
                result.salaryRange(), result.deadline(), result.jobFamily(), engine,
                result.avgConfidence());

        Long sourceId = jobMapper.findPrimarySourceId(userId, jobId);
        requirementMapper.deleteByJob(userId, jobId);
        List<RequirementEntity> items = new ArrayList<>();
        for (JobParseService.ParsedRequirement parsed : result.requirements()) {
            RequirementEntity item = new RequirementEntity();
            item.userId = userId;
            item.jobId = jobId;
            item.sourceId = sourceId;
            item.content = parsed.content();
            item.reqType = parsed.reqType();
            item.weight = parsed.weight();
            item.confidence = parsed.confidence();
            item.sortNo = parsed.sortNo();
            if (sourceId != null) {
                item.sourceStart = parsed.sourceStart();
                item.sourceEnd = parsed.sourceEnd();
            }
            items.add(item);
        }
        if (!items.isEmpty()) {
            requirementMapper.insertBatch(items);
        }
    }

    /** 引擎归一：空值或无法识别时按 AUTO；AUTO 在 AI 可用时优先 AI。 */
    private String normalizeParseEngine(String engine) {
        String value = engine == null ? "" : engine.trim().toUpperCase(Locale.ROOT);
        if ("LLM".equals(value)) {
            return "LLM";
        }
        if ("RULE".equals(value)) {
            return "RULE";
        }
        return "AUTO";
    }

    private JobEntity requireJob(long userId, long jobId) {
        JobEntity job = jobMapper.findById(userId, jobId);
        if (job == null) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        return job;
    }

    private RequirementEntity requireRequirement(long userId, long jobId, long id) {
        RequirementEntity requirement = requirementMapper.findById(userId, jobId, id);
        if (requirement == null) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        return requirement;
    }

    private String requireContent(String value) {
        if (value == null || value.isBlank()) {
            throw new BizException(ErrorCode.INVALID_PARAM, "要求项内容不能为空");
        }
        return truncate(value.trim(), REQUIREMENT_MAX_LENGTH);
    }

    private JobSummary toSummary(JobEntity row) {
        return new JobSummary(
                Long.toString(row.id),
                row.company,
                row.title,
                row.city,
                row.salaryRange,
                row.parseStatus,
                row.decision,
                row.matchScore,
                row.applicationId == null ? null : Long.toString(row.applicationId),
                row.updatedAt);
    }

    private RequirementVO toRequirementVO(RequirementEntity entity) {
        return new RequirementVO(
                Long.toString(entity.id),
                entity.content,
                entity.reqType,
                entity.weight == null ? 1 : entity.weight,
                entity.confidence,
                entity.sourceStart,
                entity.sourceEnd);
    }

    private String titleFrom(String titleHint, String jdRaw) {
        if (titleHint != null && !titleHint.isBlank()) {
            return truncate(titleHint.trim(), 200);
        }
        for (String line : jdRaw.split("\\R")) {
            if (!line.isBlank()) {
                return truncate(line.trim(), 200);
            }
        }
        return "待解析岗位";
    }

    private String duplicateToken(long jobId, String dedupeHash) {
        String raw = "dup:" + jobId + ":" + dedupeHash;
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    private String normalize(String raw) {
        return raw.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
    }

    private String sha1Hex(String value) {
        return digest("SHA-1", value);
    }

    private String sha256Hex(String value) {
        return digest("SHA-256", value);
    }

    private String digest(String algorithm, String value) {
        try {
            byte[] hash = MessageDigest.getInstance(algorithm).digest(value.getBytes(StandardCharsets.UTF_8));
            return java.util.HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(algorithm + " unavailable", ex);
        }
    }

    private OffsetDateTime toOffsetDateTime(LocalDateTime utc) {
        return utc == null ? null
                : utc.atOffset(ZoneOffset.UTC).atZoneSameInstant(USER_ZONE).toOffsetDateTime();
    }

    private LocalDateTime toUtc(OffsetDateTime value) {
        return value == null ? null : value.withOffsetSameInstant(ZoneOffset.UTC).toLocalDateTime();
    }

    private long parseId(String value, String field) {
        try {
            long id = Long.parseLong(value.trim());
            if (id <= 0) {
                throw new NumberFormatException();
            }
            return id;
        } catch (RuntimeException ex) {
            throw new BizException(ErrorCode.INVALID_PARAM, field + " 非法");
        }
    }

    private String normalizeOptional(String value) {
        return value == null ? null : value.trim();
    }

    private String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private String normalizeInitialDecision(String decision) {
        if ("APPLIED".equalsIgnoreCase(decision)) {
            return "APPLIED";
        }
        if ("ABANDONED".equalsIgnoreCase(decision)) {
            return "ABANDONED";
        }
        return "STASHED";
    }

    private String truncate(String value, int maxLength) {
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
