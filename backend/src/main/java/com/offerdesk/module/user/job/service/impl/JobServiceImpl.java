package com.offerdesk.module.user.job.service.impl;

import com.offerdesk.module.user.job.service.JobService;

import com.offerdesk.common.api.BizException;
import com.offerdesk.common.api.ErrorCode;
import com.offerdesk.common.paging.CursorCodec;
import com.offerdesk.common.paging.CursorPage;
import com.offerdesk.common.ratelimit.RateLimitService;
import com.offerdesk.common.web.RequestContext;
import com.offerdesk.common.ai.AiClient;
import com.offerdesk.module.user.ai.service.AiGate;
import com.offerdesk.common.ai.AiUnavailableException;
import com.offerdesk.module.user.ai.service.AiUsageService;
import com.offerdesk.module.user.application.domain.dto.CreateApplicationRequest;
import com.offerdesk.module.user.job.domain.dto.CreateJobRequest;
import com.offerdesk.module.user.job.domain.dto.JobAbandonRequest;
import com.offerdesk.module.user.job.domain.dto.JobDecisionRequest;
import com.offerdesk.module.user.job.domain.dto.JobMergeRequest;
import com.offerdesk.module.user.job.domain.dto.JobStashRequest;
import com.offerdesk.module.user.job.domain.dto.JobUpdateRequest;
import com.offerdesk.module.user.job.domain.dto.ParseJobRequest;
import com.offerdesk.module.user.job.domain.dto.RequirementOpsRequest;
import com.offerdesk.module.user.job.domain.entity.JobEntity;
import com.offerdesk.module.user.match.domain.entity.MatchReportEntity;
import com.offerdesk.module.user.job.domain.entity.RequirementEntity;
import com.offerdesk.common.observability.mapper.AnalyzerLogMapper;
import com.offerdesk.module.user.job.mapper.JobMapper;
import com.offerdesk.module.user.match.mapper.MatchReportMapper;
import com.offerdesk.module.user.job.mapper.RequirementMapper;
import com.offerdesk.module.user.job.support.RequirementSupport;
import com.offerdesk.module.user.job.domain.vo.JobCapabilityVO;
import com.offerdesk.module.user.job.domain.vo.JobCreatedResponse;
import com.offerdesk.module.user.job.domain.vo.JobDecisionResponse;
import com.offerdesk.module.user.job.domain.vo.JobDetailVO;
import com.offerdesk.module.user.job.domain.vo.JobSummary;
import com.offerdesk.module.user.job.domain.vo.JobUpdateResponse;
import com.offerdesk.module.user.match.domain.vo.MatchReportSummaryVO;
import com.offerdesk.module.user.job.domain.vo.ParseStatusVO;
import com.offerdesk.module.user.job.domain.vo.RequirementOpsResponse;
import com.offerdesk.module.user.job.domain.vo.RequirementVO;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.format.DateTimeParseException;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import com.offerdesk.module.user.application.support.ApplicationStatusSupport;
import com.offerdesk.module.user.account.service.AccountWriteGuard;
import com.offerdesk.module.user.account.service.DesensitizeService;
import com.offerdesk.module.user.application.service.ApplicationService;
import com.offerdesk.module.user.task.mapper.TaskMapper;
import com.offerdesk.module.user.career.service.CareerMarketService;
import com.offerdesk.module.user.job.service.AiJobParseService;
import com.offerdesk.module.user.job.service.JobCapabilityExtractionService;
import com.offerdesk.module.user.job.service.JobParseService;
import com.offerdesk.module.user.job.support.JobDuplicateSupport;

import com.offerdesk.common.util.UserTime;
import com.offerdesk.common.util.Strings;
import com.offerdesk.common.paging.PageSupport;
/**
 * 岗位业务服务：录入、解析、详情、人工修正与要求项维护。
 */
@Service
public class JobServiceImpl implements JobService {

    private static final Logger log = LoggerFactory.getLogger(JobService.class);
    private static final int REQUIREMENT_MAX_LENGTH = 512;
    private static final Set<String> PARSE_STATUSES = Set.of("PENDING", "PARSING", "PARSED", "FAILED");
    private static final Set<String> DECISIONS = Set.of("STASHED", "APPLIED", "ABANDONED");
    private static final Set<String> ABANDON_REASONS =
            Set.of("MISMATCH", "LOCATION", "SALARY", "CLOSED", "OTHER");
    private static final String PARSE_LOCK_PREFIX = "offerdesk:job:parse:";
    private static final Duration PARSE_LOCK_TTL = Duration.ofSeconds(120);

    private final JobMapper jobMapper;
    private final RequirementMapper requirementMapper;
    private final JobParseService parseService;
    private final AiJobParseService aiParseService;
    private final MatchReportMapper matchReportMapper;
    private final DesensitizeService desensitizeService;
    private final AiGate aiGate;
    private final AiUsageService aiUsageService;
    private final RateLimitService rateLimitService;
    private final ApplicationService applicationService;
    private final AnalyzerLogMapper analyzerLogMapper;
    private final CareerMarketService careerMarketService;
    private final JobCapabilityExtractionService jobCapabilityExtractionService;
    private final TaskMapper taskMapper;
    private final StringRedisTemplate redis;
    private final TransactionTemplate transactionTemplate;
    private final AccountWriteGuard accountWriteGuard;
    /** 新建岗位时的默认解析引擎：RULE / AUTO / LLM，由 ANALYZER_MODE 配置。 */
    private final String analyzerMode;
    public JobServiceImpl(JobMapper jobMapper, RequirementMapper requirementMapper, JobParseService parseService,
            AiJobParseService aiParseService, MatchReportMapper matchReportMapper,
            DesensitizeService desensitizeService,
            AiGate aiGate, AiUsageService aiUsageService, RateLimitService rateLimitService,
            ApplicationService applicationService, AnalyzerLogMapper analyzerLogMapper,
            CareerMarketService careerMarketService,
            JobCapabilityExtractionService jobCapabilityExtractionService,
            TaskMapper taskMapper, StringRedisTemplate redis,
            PlatformTransactionManager transactionManager,
            AccountWriteGuard accountWriteGuard,
            @Value("${offerdesk.analyzer.mode:RULE}") String analyzerMode) {
        this.jobMapper = jobMapper;
        this.requirementMapper = requirementMapper;
        this.parseService = parseService;
        this.aiParseService = aiParseService;
        this.matchReportMapper = matchReportMapper;
        this.desensitizeService = desensitizeService;
        this.aiGate = aiGate;
        this.aiUsageService = aiUsageService;
        this.rateLimitService = rateLimitService;
        this.applicationService = applicationService;
        this.analyzerLogMapper = analyzerLogMapper;
        this.careerMarketService = careerMarketService;
        this.jobCapabilityExtractionService = jobCapabilityExtractionService;
        this.taskMapper = taskMapper;
        this.redis = redis;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.accountWriteGuard = accountWriteGuard;
        this.analyzerMode = analyzerMode;
    }

    /**
     * 导入岗位：先做去重校验，再保存原文与来源，最后同步跑一次规则解析。
     * DB 写入放在短事务里，AI/规则解析不占用数据库连接。
     */
    public JobCreatedResponse create(CreateJobRequest request) {
        long userId = RequestContext.requireUserId();
        rateLimitService.checkUser("job-create", userId, 60, Duration.ofHours(1));
        String dedupeHash = sha1Hex(normalize(request.jdRaw()));
        Long duplicateId = jobMapper.findDuplicateId(userId, dedupeHash);
        if (duplicateId != null && !Boolean.TRUE.equals(request.ignoreDuplicate())) {
            throw new BizException(ErrorCode.DUPLICATE_RESOURCE, "检测到重复岗位", Map.of(
                    "duplicate_job_id", Long.toString(duplicateId),
                    "draft_job_id", Long.toString(duplicateId)));
        }
        if (!Boolean.TRUE.equals(request.ignoreDuplicate())) {
            Long fuzzyDuplicateId = fuzzyDuplicateId(userId, request);
            if (fuzzyDuplicateId != null) {
                throw new BizException(ErrorCode.DUPLICATE_RESOURCE, "检测到相似岗位", Map.of(
                        "duplicate_job_id", Long.toString(fuzzyDuplicateId),
                        "reason", "FUZZY_COMPANY_TITLE_CITY"));
            }
        }

        JobEntity job = new JobEntity();
        job.userId = userId;
        job.channel = request.channel() == null || request.channel().isBlank() ? "OTHER" : request.channel();
        job.sourceUrl = Strings.blankToNull(request.sourceUrl());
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
            // 岗位与初始归属同一事务：投递创建失败时不能留下“接口成功但没有投递”的半成品
            if ("APPLIED".equals(initialDecision)) {
                applicationService.create(new CreateApplicationRequest(
                        Long.toString(job.id), job.channel, OffsetDateTime.now(ZoneOffset.UTC), null, null));
            } else if ("ABANDONED".equals(initialDecision)) {
                String reason = request.abandonReason() == null ? "OTHER" : request.abandonReason();
                if (jobMapper.markAbandoned(userId, job.id, reason, null) == 0) {
                    throw new BizException(ErrorCode.ILLEGAL_TRANSITION, "岗位状态已变化，无法标记为放弃");
                }
            }
        });

        String status = parseInternal(userId, job.id, normalizeParseEngine(analyzerMode));

        JobEntity parsed = jobMapper.findById(userId, job.id);
        LocalDateTime createdAt = jobMapper.findCreatedAt(job.id);
        return new JobCreatedResponse(
                Long.toString(job.id),
                parsed == null ? status : parsed.parseStatus,
                createdAt,
                parsed == null || parsed.version == null ? 1 : parsed.version);
    }

    /**
     * 删除岗位：只允许删除没有投递记录的岗位，避免破坏投递详情和历史时间线。
     */
    @Transactional
    public void deleteJob(long jobId) {
        long userId = RequestContext.requireUserId();
        JobEntity job = requireJob(userId, jobId);
        if (applicationService.statusForJob(userId, jobId) != null) {
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION,
                    "岗位已有投递记录，不能直接删除；请先处理投递或改为放弃岗");
        }
        if (matchReportMapper.findLatestByJob(userId, jobId) != null) {
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION,
                    "岗位已有匹配报告，不能直接删除；报告和历史版本需要保留");
        }
        if (jobMapper.softDelete(userId, jobId) == 0) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        taskMapper.cancelPendingByJob(userId, jobId);
        try {
            careerMarketService.removeJobSample(job.dedupeHash);
        } catch (RuntimeException ex) {
            // 公共样本清理失败不能回滚用户删除；orphan 清理会在重建/注销任务中兜底。
            log.warn("remove career market sample failed, job_id={}: {}", jobId, ex.getMessage());
        }
    }

    /**
     * 合并重复岗位：把新 JD 追加为已有岗位的来源并重新解析，保留已有投递与报告。
     */
    public JobCreatedResponse merge(long jobId, JobMergeRequest request) {
        long userId = RequestContext.requireUserId();
        JobEntity job = requireJob(userId, jobId);
        String jdRaw = request.jdRaw();
        String dedupeHash = sha1Hex(normalize(jdRaw));
        String sourceUrl = Strings.blankToNull(request.sourceUrl());
        String sourceType = request.sourceType() == null || request.sourceType().isBlank()
                ? "TEXT" : request.sourceType();
        // 只把短写库放进事务；AI/规则解析在提交后执行，避免最长 45 秒占用数据库连接。
        transactionTemplate.executeWithoutResult(status -> {
            jobMapper.updateJdRaw(userId, jobId, jdRaw, sourceUrl, dedupeHash);
            jobMapper.insertSource(userId, jobId, sourceType, sourceUrl, jdRaw, sha256Hex(jdRaw));
        });
        String status = parseInternal(userId, jobId, normalizeParseEngine(analyzerMode));
        JobEntity saved = jobMapper.findById(userId, jobId);
        LocalDateTime createdAt = jobMapper.findCreatedAt(jobId);
        return new JobCreatedResponse(
                Long.toString(jobId),
                saved == null ? status : saved.parseStatus,
                createdAt,
                saved == null || saved.version == null ? job.version : saved.version);
    }

    /**
     * 岗位列表：关键词、解析状态、决策、岗位族筛选 + 游标分页。
     */
    public CursorPage<JobSummary> list(String q, String parseStatus, String decision,
            Boolean hasApplication, Boolean archived, String jobFamily, Integer limit, String cursor) {
        long userId = RequestContext.requireUserId();
        String statusFilter = Strings.blankToNull(parseStatus);
        if (statusFilter != null && !PARSE_STATUSES.contains(statusFilter)) {
            throw new BizException(ErrorCode.INVALID_PARAM, "parse_status 非法");
        }
        String decisionFilter = Strings.blankToNull(decision);
        if (decisionFilter != null && !DECISIONS.contains(decisionFilter)) {
            throw new BizException(ErrorCode.INVALID_PARAM, "decision 非法");
        }
        int pageSize = PageSupport.pageSize(limit);

        PageSupport.CursorPoint cursorPoint = PageSupport.decodeCursor(cursor);
        LocalDateTime cursorCreatedAt = cursorPoint.createdAt();
        Long cursorId = cursorPoint.id();

        List<JobEntity> rows = jobMapper.list(userId, Strings.blankToNull(q), statusFilter, decisionFilter,
                hasApplication, archived, Strings.blankToNull(jobFamily), cursorCreatedAt, cursorId, pageSize + 1);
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
        List<JobCapabilityVO> capabilities = jobCapabilityExtractionService.list(userId, jobId);
        MatchReportEntity latestReport = matchReportMapper.findLatestByJob(userId, jobId);
        String applicationStatus = job.applicationId == null
                ? null : applicationService.statusForJob(userId, jobId);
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
                applicationStatus,
                job.updatedAt,
                job.jdRaw,
                UserTime.toOffset(job.deadline),
                requirements,
                List.of(),
                latestReport == null ? null : toReportSummary(latestReport),
                job.version == null ? 1 : job.version,
                job.avgConfidence,
                job.parseEngine,
                capabilities);
    }

    private MatchReportSummaryVO toReportSummary(MatchReportEntity report) {
        return new MatchReportSummaryVO(
                Long.toString(report.id),
                report.resumeId == null ? null : Long.toString(report.resumeId),
                report.resumeName,
                report.resumeDeletedAt != null,
                report.resumeVersionId == null ? null : Long.toString(report.resumeVersionId),
                report.resumeVersionName,
                report.score == null ? 0 : report.score,
                report.rawScore == null ? 0 : report.rawScore,
                Boolean.TRUE.equals(report.capped),
                report.capScore,
                report.capReason,
                UserTime.toOffset(report.createdAt));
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
        String note = request == null ? null : Strings.blankToNull(request.note());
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
        String note = Strings.blankToNull(request.note());
        if (jobMapper.countApplications(userId, jobId) > 0) {
            applicationService.withdrawForJob(jobId, reason, note);
        }
        if (jobMapper.markAbandoned(userId, jobId, reason, note) == 0) {
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION, "当前状态不能放弃");
        }
        return toDecision(requireJob(userId, jobId));
    }

    /**
     * 调整岗位归属：暂存岗 / 已投岗 / 放弃岗之间切换。
     * 转暂存会撤回进行中的投递；转已投会复用已撤回的投递，没有投递时新建；
     * 转放弃沿用放弃逻辑，有进行中的投递会一并撤回并保留历史事件。
     */
    @Transactional
    public JobDecisionResponse changeDecision(long jobId, JobDecisionRequest request) {
        long userId = RequestContext.requireUserId();
        JobEntity job = requireJob(userId, jobId);
        String target = request.decision().trim().toUpperCase(Locale.ROOT);
        String note = Strings.blankToNull(request.note());
        if (target.equals(job.decision)) {
            return toDecision(job);
        }

        if ("STASHED".equals(target)) {
            String applicationStatus = applicationService.statusForJob(userId, jobId);
            if (ApplicationStatusSupport.isActive(applicationStatus)) {
                if (!ApplicationStatusSupport.isWithdrawable(applicationStatus)) {
                    throw new BizException(ErrorCode.ILLEGAL_TRANSITION,
                            "当前投递已进入不可撤回的阶段，不能转为暂存岗");
                }
                applicationService.withdrawForJob(jobId, "OTHER",
                        note == null ? "岗位转为暂存岗" : note);
            }
            if (jobMapper.markStashedFromDecision(userId, jobId, note) == 0) {
                throw new BizException(ErrorCode.ILLEGAL_TRANSITION, "当前状态不能转为暂存岗");
            }
            return toDecision(requireJob(userId, jobId));
        }

        if ("APPLIED".equals(target)) {
            if (applicationService.reopenForJob(jobId, note == null ? "岗位改为已投岗" : note)) {
                jobMapper.markApplied(userId, jobId);
            } else {
                applicationService.create(new CreateApplicationRequest(
                        Long.toString(jobId),
                        request.channel() == null ? "OTHER" : request.channel(),
                        OffsetDateTime.now(ZoneOffset.UTC), null, null));
            }
            return toDecision(requireJob(userId, jobId));
        }

        String reason = request.reason() == null
                ? "OTHER" : request.reason().trim().toUpperCase(Locale.ROOT);
        if (!ABANDON_REASONS.contains(reason)) {
            throw new BizException(ErrorCode.INVALID_PARAM, "reason 非法");
        }
        String applicationStatus = applicationService.statusForJob(userId, jobId);
        if (ApplicationStatusSupport.isActive(applicationStatus)) {
            if (!ApplicationStatusSupport.isWithdrawable(applicationStatus)) {
                throw new BizException(ErrorCode.ILLEGAL_TRANSITION,
                        "当前投递已进入不可撤回的阶段，不能放弃岗位");
            }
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
                UserTime.toOffset(job.stashAt),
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
        rateLimitService.checkUserStrict("job-parse", userId, 30, Duration.ofHours(1));
        String engine = normalizeParseEngine(request == null ? null : request.engine());
        if ("LLM".equals(engine)) {
            aiGate.requireText(userId);
        }
        String status = parseInternal(userId, jobId, engine);
        boolean parsing = "PARSING".equals(status);
        boolean parsed = "PARSED".equals(status);
        return new ParseStatusVO(null, status, parsed ? 100 : 0,
                parsing ? "RUNNING" : parsed ? "DONE" : "FAILED", 0);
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
        jobCapabilityExtractionService.extract(userId, jobId);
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
     * 模糊判重前先用规则解析提取公司/标题/城市。解析异常时跳过模糊判重，
     * 不阻断正常创建；完全相同的 JD 仍由 dedupe_hash 拦截。
     */
    private Long fuzzyDuplicateId(long userId, CreateJobRequest request) {
        try {
            JobParseService.ParseResult preview = parseService.parse(request.jdRaw(), request.titleHint());
            return JobDuplicateSupport.findDuplicate(
                    jobMapper.listDedupeCandidates(userId, 200),
                    preview.company(), preview.title(), preview.city());
        } catch (RuntimeException ex) {
            log.warn("fuzzy duplicate preview failed, skip: {}", ex.getMessage());
            return null;
        }
    }

    /**
     * 解析入口：AUTO 在 AI 可用时优先 AI，LLM 明确走 AI，RULE 只用规则。
     * AI 调用失败时回退规则并记录实际引擎，避免岗位停留在不可用状态。
     */
    /**
     * 岗位级解析锁：同一岗位并发解析只允许一个执行，避免后完成的结果覆盖先完成的结果。
     * Redis 不可用时 fail-open，保证解析本身不被缓存故障阻断。
     */
    private String parseInternal(long userId, long jobId, String engine) {
        String lockKey = PARSE_LOCK_PREFIX + userId + ":" + jobId;
        Boolean acquired = null;
        try {
            acquired = redis.opsForValue().setIfAbsent(lockKey, "1", PARSE_LOCK_TTL);
        } catch (RuntimeException ex) {
            log.warn("job parse lock unavailable, proceed without lock, job_id={}: {}", jobId, ex.getMessage());
        }
        if (Boolean.FALSE.equals(acquired)) {
            return "PARSING";
        }
        try {
            return doParseInternal(userId, jobId, engine);
        } finally {
            if (Boolean.TRUE.equals(acquired)) {
                try {
                    redis.delete(lockKey);
                } catch (RuntimeException ex) {
                    log.warn("release job parse lock failed, job_id={}: {}", jobId, ex.getMessage());
                }
            }
        }
    }

    private String doParseInternal(long userId, long jobId, String engine) {
        JobEntity job = jobMapper.findById(userId, jobId);
        if (job == null) {
            return "FAILED";
        }
        long startedAtNanos = System.nanoTime();
        String requested = normalizeParseEngine(engine);
        try {
            if (!accountWriteGuard.writable(userId)) {
                return "FAILED";
            }
            // 外部模型调用放在事务外，避免慢请求长期占用数据库连接。
            String parseText = desensitizeService.maskForUser(userId,
                    job.jdRaw == null ? "" : job.jdRaw);
            String actualEngine = "RULE";
            JobParseService.ParseResult result = null;
            AiClient.AiCompletion usage = null;
            if (!"RULE".equals(requested) && aiGate.textAvailable(userId)) {
                try {
                    AiJobParseService.Result aiResult = aiParseService.parse(parseText, job.title);
                    result = aiResult.parsed();
                    usage = aiResult.usage();
                    actualEngine = "LLM";
                } catch (AiUnavailableException ex) {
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
            AiClient.AiCompletion resolvedUsage = usage;
            Boolean applied = transactionTemplate.execute(status -> applyParseResult(userId, jobId, resolved,
                    resolvedEngine));
            if (!Boolean.TRUE.equals(applied)) {
                log.warn("parse result discarded because job/user is no longer writable, job_id={}", jobId);
                return "FAILED";
            }
            try {
                careerMarketService.ingestParsedJob(jobId);
            } catch (Exception marketEx) {
                log.warn("career market ingest failed, job_id={}: {}", jobId, marketEx.getMessage());
            }
            recordAnalyzerLog(userId, jobId, resolvedEngine, true, startedAtNanos, resolvedUsage, null);
            return "PARSED";
        } catch (Exception ex) {
            log.error("parse job failed, user_id={}, job_id={}", userId, jobId, ex);
            try {
                jobMapper.markParseFailed(userId, jobId, requested);
            } catch (Exception markEx) {
                log.warn("mark parse failed error, job_id={}", jobId, markEx);
            }
            recordAnalyzerLog(userId, jobId, "LLM".equals(requested) ? "LLM" : "RULE", false,
                    startedAtNanos, null, ex.getClass().getSimpleName());
            return "FAILED";
        }
    }

    /**
     * 管理端触发重新解析：userId 显式传入，不依赖用户端登录上下文。
     * 解析与落库逻辑与小程序端完全复用，返回 PARSED / FAILED。
     */
    public String reparseForAdmin(long userId, long jobId, String engine) {
        return parseInternal(userId, jobId, engine);
    }

    /**
     * 写一条解析分析日志（analyzer_logs）。管理端「解析任务」页面靠它展示引擎、
     * 耗时、错误类型与重试次数；日志写失败只告警，不影响解析结果本身。
     */
    private void recordAnalyzerLog(long userId, long jobId, String engine, boolean success,
            long startedAtNanos, AiClient.AiCompletion usage, String errorType) {
        try {
            int latencyMs = (int) Math.min(Integer.MAX_VALUE, (System.nanoTime() - startedAtNanos) / 1_000_000);
            String taskId = "pt_" + UUID.randomUUID().toString().replace("-", "").substring(0, 16);
            String errorTypeValue = errorType == null || errorType.length() <= 32
                    ? errorType : errorType.substring(0, 32);
            int tokensIn = usage == null ? 0 : Math.max(0, usage.tokensIn());
            int tokensOut = usage == null ? 0 : Math.max(0, usage.tokensOut());
            java.math.BigDecimal cost = usage == null ? java.math.BigDecimal.ZERO
                    : aiUsageService.costOf(usage);
            analyzerLogMapper.insert(userId, "JOB", jobId, engine, success, latencyMs,
                    tokensIn, tokensOut, errorTypeValue, cost,
                    analyzerLogMapper.countAttempts(userId, jobId), taskId,
                    RequestContext.currentRequestId());
        } catch (RuntimeException ex) {
            log.warn("write analyzer log failed, job_id={}: {}", jobId, ex.getMessage());
        }
    }

    /** 只把解析结果落库的部分放进短事务；用户已删除时返回 false，禁止重新写入要求项。 */
    private boolean applyParseResult(long userId, long jobId, JobParseService.ParseResult result, String engine) {
        if (!accountWriteGuard.writable(userId)) {
            return false;
        }
        int updated = jobMapper.updateParsedFields(userId, jobId, result.company(), result.title(), result.city(),
                result.salaryRange(), result.deadline(), result.jobFamily(), engine,
                result.avgConfidence());
        if (updated == 0) {
            return false;
        }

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
        // 要求项落库后立即归一为私人能力抽取，便于岗位详情和后续定制优化追溯。
        jobCapabilityExtractionService.extract(userId, jobId);
        return true;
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
        return JobSummary.of(row);
    }

    private RequirementVO toRequirementVO(RequirementEntity entity) {
        return new RequirementVO(
                Long.toString(entity.id),
                entity.content,
                entity.reqType,
                RequirementSupport.isSoft(entity.content),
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

}
