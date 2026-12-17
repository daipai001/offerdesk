package com.offerdesk.module.user.job.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.offerdesk.common.ai.AiClient;
import com.offerdesk.common.ai.AiUnavailableException;
import com.offerdesk.common.api.BizException;
import com.offerdesk.common.api.ErrorCode;
import com.offerdesk.common.observability.mapper.AnalyzerLogMapper;
import com.offerdesk.common.paging.CursorPage;
import com.offerdesk.common.ratelimit.RateLimitService;
import com.offerdesk.common.web.RequestContext;
import com.offerdesk.module.user.account.service.AccountWriteGuard;
import com.offerdesk.module.user.account.service.DesensitizeService;
import com.offerdesk.module.user.ai.service.AiGate;
import com.offerdesk.module.user.ai.service.AiUsageService;
import com.offerdesk.module.user.application.domain.dto.CreateApplicationRequest;
import com.offerdesk.module.user.application.service.ApplicationService;
import com.offerdesk.module.user.career.service.CareerMarketService;
import com.offerdesk.module.user.job.domain.dto.CreateJobRequest;
import com.offerdesk.module.user.job.domain.dto.JobAbandonRequest;
import com.offerdesk.module.user.job.domain.dto.JobDecisionRequest;
import com.offerdesk.module.user.job.domain.dto.JobMergeRequest;
import com.offerdesk.module.user.job.domain.dto.JobStashRequest;
import com.offerdesk.module.user.job.domain.dto.JobUpdateRequest;
import com.offerdesk.module.user.job.domain.dto.ParseJobRequest;
import com.offerdesk.module.user.job.domain.dto.RequirementOpsRequest;
import com.offerdesk.module.user.job.domain.entity.JobEntity;
import com.offerdesk.module.user.job.domain.entity.RequirementEntity;
import com.offerdesk.module.user.job.domain.vo.JobCapabilityVO;
import com.offerdesk.module.user.job.domain.vo.JobCreatedResponse;
import com.offerdesk.module.user.job.domain.vo.JobDecisionResponse;
import com.offerdesk.module.user.job.domain.vo.JobDetailVO;
import com.offerdesk.module.user.job.domain.vo.JobUpdateResponse;
import com.offerdesk.module.user.job.domain.vo.ParseStatusVO;
import com.offerdesk.module.user.job.domain.vo.RequirementOpsResponse;
import com.offerdesk.module.user.job.domain.vo.RequirementVO;
import com.offerdesk.module.user.job.mapper.JobMapper;
import com.offerdesk.module.user.job.mapper.RequirementMapper;
import com.offerdesk.module.user.job.service.impl.JobServiceImpl;
import com.offerdesk.module.user.match.domain.entity.MatchReportEntity;
import com.offerdesk.module.user.match.mapper.MatchReportMapper;
import com.offerdesk.module.user.task.mapper.TaskMapper;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

class JobServiceImplTest {

    private final JobMapper jobMapper = mock(JobMapper.class);
    private final RequirementMapper requirementMapper = mock(RequirementMapper.class);
    private final JobParseService parseService = mock(JobParseService.class);
    private final AiJobParseService aiParseService = mock(AiJobParseService.class);
    private final MatchReportMapper matchReportMapper = mock(MatchReportMapper.class);
    private final DesensitizeService desensitizeService = mock(DesensitizeService.class);
    private final AiGate aiGate = mock(AiGate.class);
    private final AiUsageService aiUsageService = mock(AiUsageService.class);
    private final RateLimitService rateLimitService = mock(RateLimitService.class);
    private final ApplicationService applicationService = mock(ApplicationService.class);
    private final AnalyzerLogMapper analyzerLogMapper = mock(AnalyzerLogMapper.class);
    private final CareerMarketService careerMarketService = mock(CareerMarketService.class);
    private final JobCapabilityExtractionService jobCapabilityExtractionService =
            mock(JobCapabilityExtractionService.class);
    private final TaskMapper taskMapper = mock(TaskMapper.class);
    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    @SuppressWarnings("unchecked")
    private final ValueOperations<String, String> valueOps = mock(ValueOperations.class);
    private final PlatformTransactionManager transactionManager = mock(PlatformTransactionManager.class);
    private final AccountWriteGuard accountWriteGuard = mock(AccountWriteGuard.class);

    private JobServiceImpl service;

    @BeforeEach
    void setUp() {
        when(transactionManager.getTransaction(any())).thenAnswer(invocation -> new SimpleTransactionStatus());
        service = new JobServiceImpl(jobMapper, requirementMapper, parseService, aiParseService,
                matchReportMapper, desensitizeService, aiGate, aiUsageService, rateLimitService,
                applicationService, analyzerLogMapper, careerMarketService,
                jobCapabilityExtractionService, taskMapper, redis, transactionManager,
                accountWriteGuard, "RULE");
        RequestContext.setUserId(9L);
    }

    @AfterEach
    void tearDown() {
        RequestContext.clear();
    }

    @Test
    void createInsertsJobAndAppliesRuleParseResult() {
        String jd = "Java 后端工程师\n任职要求：熟悉 Java";
        when(jobMapper.findDuplicateId(eq(9L), anyString())).thenReturn(null);
        when(parseService.parse(jd, null)).thenReturn(parseResult("Acme", "Java 后端工程师", "广州", List.of()));
        when(jobMapper.listDedupeCandidates(9L, 200)).thenReturn(List.of());
        doAnswer(invocation -> {
            JobEntity job = invocation.getArgument(0);
            job.id = 101L;
            return 1;
        }).when(jobMapper).insert(any(JobEntity.class));
        when(redis.opsForValue()).thenReturn(valueOps);
        when(valueOps.setIfAbsent(anyString(), eq("1"), any(Duration.class))).thenReturn(true);
        JobEntity pending = job(101L);
        pending.parseStatus = "PENDING";
        pending.jdRaw = jd;
        pending.title = "Java 后端工程师";
        JobEntity parsed = job(101L);
        parsed.parseStatus = "PARSED";
        parsed.version = 2;
        when(jobMapper.findById(9L, 101L)).thenReturn(pending, parsed);
        when(accountWriteGuard.writable(9L)).thenReturn(true);
        when(desensitizeService.maskForUser(9L, jd)).thenReturn("masked");
        JobParseService.ParsedRequirement requirement = new JobParseService.ParsedRequirement(
                "熟悉 Java", "SKILL", 3, new BigDecimal("0.9"), 10, 19, 1);
        when(parseService.parse("masked", "Java 后端工程师"))
                .thenReturn(parseResult("Acme", "Java 后端工程师", "广州", List.of(requirement)));
        when(jobMapper.updateParsedFields(eq(9L), eq(101L), eq("Acme"), eq("Java 后端工程师"),
                eq("广州"), any(), any(), eq("TECH"), eq("RULE"), any())).thenReturn(1);
        when(jobMapper.findPrimarySourceId(9L, 101L)).thenReturn(55L);
        when(requirementMapper.insertBatch(anyList())).thenReturn(1);
        when(analyzerLogMapper.countAttempts(9L, 101L)).thenReturn(1);
        when(careerMarketService.ingestParsedJob(101L)).thenThrow(new RuntimeException("market down"));
        LocalDateTime createdAt = LocalDateTime.of(2026, 12, 17, 9, 0);
        when(jobMapper.findCreatedAt(101L)).thenReturn(createdAt);

        JobCreatedResponse response = service.create(
                new CreateJobRequest(jd, "", null, null, "", null, null, null));

        assertEquals("101", response.id());
        assertEquals("PARSED", response.parseStatus());
        assertEquals(2, response.version());
        assertEquals(createdAt, response.createdAt());
        ArgumentCaptor<JobEntity> inserted = ArgumentCaptor.forClass(JobEntity.class);
        verify(jobMapper).insert(inserted.capture());
        assertEquals("OTHER", inserted.getValue().channel);
        assertEquals("Java 后端工程师", inserted.getValue().title);
        assertEquals(40, inserted.getValue().dedupeHash.length());
        verify(jobMapper).insertSource(eq(9L), eq(101L), eq("TEXT"), isNull(), eq(jd), anyString());
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<RequirementEntity>> batch = ArgumentCaptor.forClass(List.class);
        verify(requirementMapper).insertBatch(batch.capture());
        assertEquals(1, batch.getValue().size());
        assertEquals("熟悉 Java", batch.getValue().get(0).content);
        assertEquals(55L, batch.getValue().get(0).sourceId);
        assertEquals(10, batch.getValue().get(0).sourceStart);
        assertEquals(19, batch.getValue().get(0).sourceEnd);
        verify(jobCapabilityExtractionService).extract(9L, 101L);
        verify(redis).delete("offerdesk:job:parse:9:101");
    }

    @Test
    void createRejectsDuplicateAndSupportsIgnoreDuplicateAndFuzzyPreviewFallback() {
        JobEntity candidate = job(88L);
        candidate.company = "Acme";
        candidate.title = "Java 后端";
        candidate.city = "广州";
        CreateJobRequest request = new CreateJobRequest(
                "Java 后端工程师\n任职要求：熟悉 Java", null, null, null, null, null, null, null);
        when(jobMapper.findDuplicateId(eq(9L), anyString())).thenReturn(77L);
        assertEquals(ErrorCode.DUPLICATE_RESOURCE, assertThrows(BizException.class,
                () -> service.create(request)).errorCode());

        when(jobMapper.findDuplicateId(eq(9L), anyString())).thenReturn(null);
        when(parseService.parse(request.jdRaw(), null))
                .thenReturn(parseResult("Acme", "Java 后端", "广州", List.of()));
        when(jobMapper.listDedupeCandidates(9L, 200)).thenReturn(List.of(candidate));
        BizException fuzzy = assertThrows(BizException.class, () -> service.create(request));
        assertEquals(ErrorCode.DUPLICATE_RESOURCE, fuzzy.errorCode());
        assertEquals("88", ((Map<?, ?>) fuzzy.data()).get("duplicate_job_id"));

        CreateJobRequest ignore = new CreateJobRequest(
                request.jdRaw(), "BOSS", "https://example.com/job", "后端", "LINK", null, null, true);
        doAnswer(invocation -> {
            JobEntity job = invocation.getArgument(0);
            job.id = 102L;
            return 1;
        }).when(jobMapper).insert(any(JobEntity.class));
        when(jobMapper.findById(9L, 102L)).thenReturn(null);
        when(redis.opsForValue()).thenReturn(valueOps);
        when(valueOps.setIfAbsent(anyString(), eq("1"), any(Duration.class))).thenReturn(false);

        JobCreatedResponse response = service.create(ignore);

        assertEquals("102", response.id());
        assertEquals("PARSING", response.parseStatus());
        assertEquals(1, response.version());
        verify(jobMapper).insertSource(eq(9L), eq(102L), eq("LINK"), eq("https://example.com/job"),
                eq(ignore.jdRaw()), anyString());
    }

    @Test
    void createHandlesAppliedAndAbandonedInitialDecisions() {
        String jd = "Java 后端 JD";
        when(jobMapper.findDuplicateId(eq(9L), anyString())).thenReturn(null);
        when(parseService.parse(jd, "后端")).thenThrow(new RuntimeException("preview failed"));
        doAnswer(invocation -> {
            JobEntity job = invocation.getArgument(0);
            job.id = 103L;
            return 1;
        }).when(jobMapper).insert(any(JobEntity.class));
        when(redis.opsForValue()).thenReturn(valueOps);
        when(valueOps.setIfAbsent(anyString(), eq("1"), any(Duration.class))).thenReturn(false);
        when(jobMapper.findById(9L, 103L)).thenReturn(null);

        service.create(new CreateJobRequest(jd, "BOSS", null, "后端", null, "APPLIED", null, null));
        verify(applicationService).create(any(CreateApplicationRequest.class));

        when(jobMapper.markAbandoned(eq(9L), eq(103L), eq("SALARY"), isNull())).thenReturn(1);
        service.create(new CreateJobRequest(jd, "BOSS", null, "后端", null, "ABANDONED", "SALARY", null));
        verify(jobMapper).markAbandoned(9L, 103L, "SALARY", null);

        when(jobMapper.markAbandoned(eq(9L), eq(103L), eq("OTHER"), isNull())).thenReturn(0);
        assertEquals(ErrorCode.ILLEGAL_TRANSITION, assertThrows(BizException.class,
                () -> service.create(new CreateJobRequest(jd, "BOSS", null, "后端", null, "ABANDONED", null, null)))
                .errorCode());
    }

    @Test
    void deleteJobRejectsReferencedJobsAndSwallowsMarketCleanupFailure() {
        when(jobMapper.findById(9L, 101L)).thenReturn(null);
        assertThrows(BizException.class, () -> service.deleteJob(101L));

        JobEntity job = job(101L);
        when(jobMapper.findById(9L, 101L)).thenReturn(job);
        when(applicationService.statusForJob(9L, 101L)).thenReturn("APPLIED");
        assertEquals(ErrorCode.ILLEGAL_TRANSITION, assertThrows(BizException.class,
                () -> service.deleteJob(101L)).errorCode());

        when(applicationService.statusForJob(9L, 101L)).thenReturn(null);
        when(matchReportMapper.findLatestByJob(9L, 101L)).thenReturn(new MatchReportEntity());
        assertEquals(ErrorCode.ILLEGAL_TRANSITION, assertThrows(BizException.class,
                () -> service.deleteJob(101L)).errorCode());

        when(matchReportMapper.findLatestByJob(9L, 101L)).thenReturn(null);
        when(jobMapper.softDelete(9L, 101L)).thenReturn(0);
        assertEquals(ErrorCode.NOT_FOUND, assertThrows(BizException.class,
                () -> service.deleteJob(101L)).errorCode());

        when(jobMapper.softDelete(9L, 101L)).thenReturn(1);
        doThrow(new RuntimeException("sample down")).when(careerMarketService).removeJobSample(job.dedupeHash);

        service.deleteJob(101L);

        verify(taskMapper).cancelPendingByJob(9L, 101L);
        verify(careerMarketService).removeJobSample(job.dedupeHash);
    }

    @Test
    void mergeAppendsSourceAndReparsesWithFallbackVersion() {
        JobEntity job = job(101L);
        job.version = 4;
        when(jobMapper.findById(9L, 101L)).thenReturn(job, (JobEntity) null);
        when(redis.opsForValue()).thenReturn(valueOps);
        when(valueOps.setIfAbsent(anyString(), eq("1"), any(Duration.class))).thenReturn(false);
        LocalDateTime createdAt = LocalDateTime.of(2026, 12, 17, 10, 0);
        when(jobMapper.findCreatedAt(101L)).thenReturn(createdAt);

        JobCreatedResponse response = service.merge(101L,
                new JobMergeRequest("新 JD 原文", "LINK", "https://example.com/a", "后端"));

        assertEquals("101", response.id());
        assertEquals("PARSING", response.parseStatus());
        assertEquals(4, response.version());
        assertEquals(createdAt, response.createdAt());
        verify(jobMapper).updateJdRaw(eq(9L), eq(101L), eq("新 JD 原文"),
                eq("https://example.com/a"), anyString());
        verify(jobMapper).insertSource(eq(9L), eq(101L), eq("LINK"), eq("https://example.com/a"),
                eq("新 JD 原文"), anyString());

        JobEntity saved = job(101L);
        saved.parseStatus = "PARSED";
        saved.version = 5;
        when(jobMapper.findById(9L, 101L)).thenReturn(job, saved);
        JobCreatedResponse parsed = service.merge(101L,
                new JobMergeRequest("另一个 JD", null, null, null));
        assertEquals("PARSED", parsed.parseStatus());
        assertEquals(5, parsed.version());
    }

    @Test
    void listValidatesFiltersAndBuildsCursorPage() {
        assertEquals(ErrorCode.INVALID_PARAM, assertThrows(BizException.class,
                () -> service.list(null, "BAD", null, null, null, null, 10, null)).errorCode());
        assertEquals(ErrorCode.INVALID_PARAM, assertThrows(BizException.class,
                () -> service.list(null, null, "BAD", null, null, null, 10, null)).errorCode());

        JobEntity first = job(1L);
        first.createdAt = LocalDateTime.of(2026, 12, 17, 10, 0);
        first.applicationId = 44L;
        JobEntity second = job(2L);
        second.createdAt = LocalDateTime.of(2026, 12, 17, 9, 0);
        JobEntity third = job(3L);
        third.createdAt = LocalDateTime.of(2026, 12, 17, 8, 0);
        when(jobMapper.list(eq(9L), isNull(), isNull(), isNull(), isNull(), isNull(),
                isNull(), isNull(), isNull(), eq(3))).thenReturn(List.of(first, second, third));

        CursorPage<com.offerdesk.module.user.job.domain.vo.JobSummary> page =
                service.list("  ", null, null, null, null, null, 2, null);

        assertEquals(2, page.items().size());
        assertNotNull(page.nextCursor());
        assertEquals("1", page.items().get(0).id());
        assertEquals("44", page.items().get(0).applicationId());
        assertEquals("2", page.items().get(1).id());

        when(jobMapper.list(eq(9L), eq("java"), eq("PARSED"), eq("STASHED"), eq(true), eq(false),
                eq("TECH"), isNull(), isNull(), eq(11))).thenReturn(List.of(first, second));
        CursorPage<com.offerdesk.module.user.job.domain.vo.JobSummary> filtered =
                service.list("java", "PARSED", "STASHED", true, false, "TECH", 10, null);
        assertEquals(2, filtered.items().size());
        assertNull(filtered.nextCursor());
    }

    @Test
    void detailMapsRequirementReportApplicationAndCapabilities() {
        when(jobMapper.findById(9L, 999L)).thenReturn(null);
        assertThrows(BizException.class, () -> service.detail(999L));

        JobEntity job = job(101L);
        job.company = "Acme";
        job.city = "广州";
        job.salaryRange = "20-30K";
        job.jobFamily = "TECH";
        job.matchScore = 80;
        job.applicationId = 44L;
        job.parseProgress = 100;
        job.deadline = LocalDateTime.of(2026, 12, 31, 16, 0);
        job.avgConfidence = new BigDecimal("0.88");
        job.parseEngine = "RULE";
        job.version = null;
        when(jobMapper.findById(9L, 101L)).thenReturn(job);
        RequirementEntity requirement = requirement(10L, "熟悉 Java");
        requirement.reqType = "SKILL";
        requirement.weight = 3;
        requirement.confidence = new BigDecimal("0.9");
        requirement.sourceStart = 3;
        requirement.sourceEnd = 13;
        when(requirementMapper.listByJob(9L, 101L)).thenReturn(List.of(requirement));
        when(jobCapabilityExtractionService.list(9L, 101L)).thenReturn(List.of(
                new JobCapabilityVO("JAVA", "Java", 3, new BigDecimal("0.9"), "10", "熟悉 Java", "RULE")));
        MatchReportEntity report = new MatchReportEntity();
        report.id = 66L;
        report.resumeId = 7L;
        report.resumeName = "简历";
        report.resumeVersionId = 8L;
        report.resumeVersionName = "v2";
        report.resumeDeletedAt = LocalDateTime.of(2026, 12, 1, 0, 0);
        report.score = 82;
        report.rawScore = 86;
        report.capped = true;
        report.capScore = 82;
        report.capReason = "学历";
        report.createdAt = LocalDateTime.of(2026, 12, 17, 9, 0);
        when(matchReportMapper.findLatestByJob(9L, 101L)).thenReturn(report);
        when(applicationService.statusForJob(9L, 101L)).thenReturn("APPLIED");

        JobDetailVO detail = service.detail(101L);

        assertEquals("101", detail.id());
        assertEquals("Acme", detail.company());
        assertEquals("44", detail.applicationId());
        assertEquals("APPLIED", detail.applicationStatus());
        assertEquals(1, detail.requirements().size());
        assertEquals("10", detail.requirements().get(0).id());
        assertEquals(3, detail.requirements().get(0).weight());
        assertNotNull(detail.latestReport());
        assertEquals("66", detail.latestReport().id());
        assertEquals("7", detail.latestReport().resumeId());
        assertTrue(detail.latestReport().resumeDeleted());
        assertEquals("8", detail.latestReport().resumeVersionId());
        assertEquals(82, detail.latestReport().score());
        assertEquals(86, detail.latestReport().rawScore());
        assertTrue(detail.latestReport().capped());
        assertEquals(1, detail.version());
        assertEquals("RULE", detail.parseEngine());
        assertEquals(1, detail.capabilities().size());

        JobEntity minimal = job(102L);
        minimal.version = 2;
        when(jobMapper.findById(9L, 102L)).thenReturn(minimal);
        when(requirementMapper.listByJob(9L, 102L)).thenReturn(List.of());
        when(jobCapabilityExtractionService.list(9L, 102L)).thenReturn(List.of());
        when(matchReportMapper.findLatestByJob(9L, 102L)).thenReturn(null);

        JobDetailVO empty = service.detail(102L);

        assertNull(empty.applicationStatus());
        assertNull(empty.latestReport());
        assertNull(empty.deadline());
        assertEquals(2, empty.version());
    }

    @Test
    void stashRejectsInvalidStatesAndUpdatesNote() {
        JobEntity applied = job(101L);
        applied.decision = "APPLIED";
        when(jobMapper.findById(9L, 101L)).thenReturn(applied);
        assertEquals(ErrorCode.ILLEGAL_TRANSITION, assertThrows(BizException.class,
                () -> service.stash(101L, new JobStashRequest("note"))).errorCode());

        JobEntity abandoned = job(102L);
        abandoned.decision = "ABANDONED";
        when(jobMapper.findById(9L, 102L)).thenReturn(abandoned);
        assertThrows(BizException.class, () -> service.stash(102L, null));

        JobEntity stashed = job(103L);
        stashed.decision = "STASHED";
        when(jobMapper.findById(9L, 103L)).thenReturn(stashed);
        when(jobMapper.countApplications(9L, 103L)).thenReturn(1L);
        assertThrows(BizException.class, () -> service.stash(103L, null));

        when(jobMapper.countApplications(9L, 103L)).thenReturn(0L);
        when(jobMapper.markStashed(9L, 103L, "等简历")).thenReturn(0);
        assertThrows(BizException.class, () -> service.stash(103L, new JobStashRequest("等简历")));

        JobEntity updated = job(103L);
        updated.decisionNote = "等简历";
        updated.stashAt = LocalDateTime.of(2026, 12, 17, 9, 0);
        when(jobMapper.findById(9L, 103L)).thenReturn(stashed, updated);
        when(jobMapper.markStashed(9L, 103L, "等简历")).thenReturn(1);

        JobDecisionResponse response = service.stash(103L, new JobStashRequest(" 等简历 "));

        assertEquals("103", response.id());
        assertEquals("STASHED", response.decision());
        assertEquals("等简历", response.note());
        assertNotNull(response.stashAt());
        verify(jobMapper, times(2)).markStashed(9L, 103L, "等简历");

        JobEntity blankNoteJob = job(104L);
        when(jobMapper.findById(9L, 104L)).thenReturn(job(104L), blankNoteJob);
        when(jobMapper.countApplications(9L, 104L)).thenReturn(0L);
        when(jobMapper.markStashed(9L, 104L, null)).thenReturn(1);
        service.stash(104L, new JobStashRequest("   "));
        verify(jobMapper).markStashed(9L, 104L, null);
    }

    @Test
    void abandonValidatesWithdrawsAndUpdates() {
        JobEntity job = job(101L);
        when(jobMapper.findById(9L, 101L)).thenReturn(job);
        assertEquals(ErrorCode.INVALID_PARAM, assertThrows(BizException.class,
                () -> service.abandon(101L, new JobAbandonRequest("bad", null))).errorCode());

        JobEntity already = job(102L);
        already.decision = "ABANDONED";
        when(jobMapper.findById(9L, 102L)).thenReturn(already);
        assertEquals(ErrorCode.ILLEGAL_TRANSITION, assertThrows(BizException.class,
                () -> service.abandon(102L, new JobAbandonRequest("OTHER", null))).errorCode());

        when(jobMapper.countApplications(9L, 101L)).thenReturn(1L);
        when(jobMapper.markAbandoned(eq(9L), eq(101L), eq("SALARY"), eq("too low"))).thenReturn(0);
        assertEquals(ErrorCode.ILLEGAL_TRANSITION, assertThrows(BizException.class,
                () -> service.abandon(101L, new JobAbandonRequest(" salary ", "too low"))).errorCode());
        verify(applicationService).withdrawForJob(101L, "SALARY", "too low");

        JobEntity updated = job(101L);
        updated.decision = "ABANDONED";
        updated.decisionNote = "too low";
        when(jobMapper.findById(9L, 101L)).thenReturn(job, updated);
        when(jobMapper.markAbandoned(eq(9L), eq(101L), eq("SALARY"), eq("too low"))).thenReturn(1);

        JobDecisionResponse response = service.abandon(101L, new JobAbandonRequest("salary", "too low"));

        assertEquals("ABANDONED", response.decision());
        assertEquals("too low", response.note());
    }

    @Test
    void changeDecisionCoversStashedAppliedAbandonedAndRejections() {
        JobEntity stashed = job(101L);
        when(jobMapper.findById(9L, 101L)).thenReturn(stashed);
        JobDecisionResponse same = service.changeDecision(101L,
                new JobDecisionRequest("STASHED", null, null, null));
        assertEquals("STASHED", same.decision());
        verify(jobMapper, never()).markStashedFromDecision(anyLong(), anyLong(), any());

        JobEntity applied = job(102L);
        applied.decision = "APPLIED";
        when(jobMapper.findById(9L, 102L)).thenReturn(applied);
        when(applicationService.statusForJob(9L, 102L)).thenReturn("OFFER");
        assertEquals(ErrorCode.ILLEGAL_TRANSITION, assertThrows(BizException.class,
                () -> service.changeDecision(102L, new JobDecisionRequest("STASHED", null, null, null)))
                .errorCode());

        when(applicationService.statusForJob(9L, 102L)).thenReturn("APPLIED");
        when(jobMapper.markStashedFromDecision(9L, 102L, "note")).thenReturn(0);
        assertThrows(BizException.class,
                () -> service.changeDecision(102L, new JobDecisionRequest("STASHED", null, null, "note")));

        JobEntity backToStash = job(102L);
        backToStash.decision = "STASHED";
        when(jobMapper.markStashedFromDecision(9L, 102L, "自定义")).thenReturn(1);
        when(jobMapper.findById(9L, 102L)).thenReturn(applied, backToStash);
        JobDecisionResponse stashedResponse = service.changeDecision(102L,
                new JobDecisionRequest("STASHED", null, null, "自定义"));
        assertEquals("STASHED", stashedResponse.decision());
        verify(applicationService).withdrawForJob(102L, "OTHER", "自定义");

        JobEntity stashReopen = job(103L);
        when(jobMapper.findById(9L, 103L)).thenReturn(stashReopen);
        when(applicationService.reopenForJob(103L, "岗位改为已投岗")).thenReturn(true);
        JobEntity reopened = job(103L);
        reopened.decision = "APPLIED";
        when(jobMapper.findById(9L, 103L)).thenReturn(stashReopen, reopened);
        assertEquals("APPLIED", service.changeDecision(103L,
                new JobDecisionRequest("APPLIED", null, null, null)).decision());
        verify(jobMapper).markApplied(9L, 103L);

        JobEntity stashCreate = job(104L);
        when(jobMapper.findById(9L, 104L)).thenReturn(stashCreate);
        when(applicationService.reopenForJob(104L, "转投")).thenReturn(false);
        JobEntity appliedNew = job(104L);
        appliedNew.decision = "APPLIED";
        when(jobMapper.findById(9L, 104L)).thenReturn(stashCreate, appliedNew);
        service.changeDecision(104L, new JobDecisionRequest("APPLIED", null, null, "转投"));
        verify(applicationService).create(any(CreateApplicationRequest.class));

        when(applicationService.reopenForJob(105L, "岗位改为已投岗")).thenReturn(false);
        when(jobMapper.findById(9L, 105L)).thenReturn(job(105L));
        service.changeDecision(105L, new JobDecisionRequest("APPLIED", "BOSS", null, null));
        ArgumentCaptor<CreateApplicationRequest> createRequest =
                ArgumentCaptor.forClass(CreateApplicationRequest.class);
        verify(applicationService, times(2)).create(createRequest.capture());
        assertEquals("BOSS", createRequest.getAllValues().get(1).applicationChannel());
    }

    @Test
    void changeDecisionToAbandonedValidatesReasonAndWithdrawsActiveApplication() {
        JobEntity job = job(106L);
        when(jobMapper.findById(9L, 106L)).thenReturn(job);
        assertEquals(ErrorCode.INVALID_PARAM, assertThrows(BizException.class,
                () -> service.changeDecision(106L,
                        new JobDecisionRequest("ABANDONED", null, "BAD", null))).errorCode());

        when(applicationService.statusForJob(9L, 106L)).thenReturn("OFFER");
        assertEquals(ErrorCode.ILLEGAL_TRANSITION, assertThrows(BizException.class,
                () -> service.changeDecision(106L,
                        new JobDecisionRequest("ABANDONED", null, null, null))).errorCode());

        when(applicationService.statusForJob(9L, 106L)).thenReturn("VIEWED");
        when(jobMapper.markAbandoned(eq(9L), eq(106L), eq("OTHER"), isNull())).thenReturn(0);
        assertThrows(BizException.class,
                () -> service.changeDecision(106L, new JobDecisionRequest("ABANDONED", null, null, null)));
        verify(applicationService).withdrawForJob(106L, "OTHER", null);

        JobEntity abandoned = job(106L);
        abandoned.decision = "ABANDONED";
        when(jobMapper.findById(9L, 106L)).thenReturn(job, abandoned);
        when(jobMapper.markAbandoned(eq(9L), eq(106L), eq("MISMATCH"), eq("no"))).thenReturn(1);
        JobDecisionResponse response = service.changeDecision(106L,
                new JobDecisionRequest("ABANDONED", null, "mismatch", "no"));
        assertEquals("ABANDONED", response.decision());
    }

    @Test
    void parseJobCoversCachedStateForceLlmLockAndFailureBranches() {
        JobEntity parsed = job(101L);
        parsed.parseStatus = "PARSED";
        parsed.parseProgress = 100;
        when(jobMapper.findById(9L, 101L)).thenReturn(parsed);

        ParseStatusVO cached = service.parseJob(101L, null);
        assertEquals("PARSED", cached.parseStatus());
        assertEquals(100, cached.progress());
        assertEquals("DONE", cached.stage());
        verify(rateLimitService, never()).checkUserStrict(anyString(), anyLong(), anyInt(), any());

        when(redis.opsForValue()).thenReturn(valueOps);
        when(valueOps.setIfAbsent(anyString(), eq("1"), any(Duration.class))).thenReturn(false);

        ParseStatusVO locked = service.parseJob(101L, new ParseJobRequest("LLM", true));

        assertEquals("PARSING", locked.parseStatus());
        assertEquals("RUNNING", locked.stage());
        verify(rateLimitService).checkUserStrict("job-parse", 9L, 30, Duration.ofHours(1));
        verify(aiGate).requireText(9L);

        JobEntity failed = job(102L);
        failed.parseStatus = "FAILED";
        when(jobMapper.findById(9L, 102L)).thenReturn(failed, (JobEntity) null);
        when(redis.opsForValue()).thenThrow(new RuntimeException("redis down"));

        ParseStatusVO failOpen = service.parseJob(102L, new ParseJobRequest("RULE", true));
        assertEquals("FAILED", failOpen.parseStatus());
        assertEquals("FAILED", failOpen.stage());
    }

    @Test
    void parseStatusMapsAllStatesAndProgressDefaults() {
        JobEntity parsed = job(101L);
        parsed.parseStatus = "PARSED";
        parsed.parseProgress = null;
        when(jobMapper.findById(9L, 101L)).thenReturn(parsed);
        assertEquals("DONE", service.parseStatus(101L).stage());
        assertEquals(100, service.parseStatus(101L).progress());

        parsed.parseStatus = "FAILED";
        parsed.parseProgress = 40;
        assertEquals("FAILED", service.parseStatus(101L).stage());
        assertEquals(40, service.parseStatus(101L).progress());

        parsed.parseStatus = "PARSING";
        assertEquals("PARSING", service.parseStatus(101L).stage());

        parsed.parseStatus = null;
        parsed.parseProgress = null;
        assertEquals("WAITING", service.parseStatus(101L).stage());
        assertEquals(0, service.parseStatus(101L).progress());

        when(jobMapper.findById(9L, 999L)).thenReturn(null);
        assertThrows(BizException.class, () -> service.parseStatus(999L));
    }

    @Test
    void parseInternalCoversAiSuccessFallbackFailureAndLogFailures() {
        String jd = "Java JD";
        JobEntity job = job(101L);
        job.jdRaw = jd;
        job.title = "Java 后端";
        when(jobMapper.findById(9L, 101L)).thenReturn(job);
        when(redis.opsForValue()).thenReturn(valueOps);
        when(valueOps.setIfAbsent(anyString(), eq("1"), any(Duration.class))).thenReturn(true);
        when(accountWriteGuard.writable(9L)).thenReturn(true);
        when(desensitizeService.maskForUser(9L, jd)).thenReturn("masked");
        when(aiGate.textAvailable(9L)).thenReturn(true);
        AiClient.AiCompletion completion = new AiClient.AiCompletion("{}", 100, 50, 300);
        JobParseService.ParseResult aiResult =
                parseResult("Acme", "Java 后端", "广州", List.of());
        when(aiParseService.parse("masked", "Java 后端"))
                .thenReturn(new AiJobParseService.Result(aiResult, completion));
        when(aiUsageService.costOf(completion)).thenReturn(new BigDecimal("0.12"));
        when(jobMapper.updateParsedFields(anyLong(), anyLong(), any(), any(), any(), any(), any(),
                any(), any(), any())).thenReturn(1);
        when(jobMapper.findPrimarySourceId(9L, 101L)).thenReturn(null);
        when(analyzerLogMapper.insert(anyLong(), anyString(), anyLong(), anyString(), eq(true),
                anyInt(), anyInt(), anyInt(), isNull(), any(), anyInt(), anyString(), any()))
                .thenThrow(new RuntimeException("log down"));
        doThrow(new RuntimeException("market down")).when(careerMarketService).ingestParsedJob(101L);

        String aiStatus = service.reparseForAdmin(9L, 101L, "AUTO");

        assertEquals("PARSED", aiStatus);
        verify(aiParseService).parse("masked", "Java 后端");
        verify(requirementMapper, never()).insertBatch(anyList());

        when(aiParseService.parse("masked", "Java 后端"))
                .thenThrow(new AiUnavailableException("ai down"));
        when(parseService.parse("masked", "Java 后端")).thenReturn(aiResult);
        assertEquals("PARSED", service.reparseForAdmin(9L, 101L, "LLM"));

        when(aiGate.textAvailable(9L)).thenReturn(false);
        when(parseService.parse("masked", "Java 后端"))
                .thenThrow(new RuntimeException("parse boom"));
        doThrow(new RuntimeException("mark down")).when(jobMapper).markParseFailed(9L, 101L, "RULE");
        when(analyzerLogMapper.insert(anyLong(), anyString(), anyLong(), anyString(), eq(false),
                anyInt(), anyInt(), anyInt(), any(), any(), anyInt(), anyString(), any()))
                .thenThrow(new RuntimeException("log down"));

        assertEquals("FAILED", service.reparseForAdmin(9L, 101L, "LLM"));
        verify(jobMapper).markParseFailed(9L, 101L, "LLM");

        when(accountWriteGuard.writable(9L)).thenReturn(false);
        assertEquals("FAILED", service.reparseForAdmin(9L, 101L, "RULE"));

        when(accountWriteGuard.writable(9L)).thenReturn(true, false);
        when(aiGate.textAvailable(9L)).thenReturn(false);
        org.mockito.Mockito.doReturn(aiResult).when(parseService).parse("masked", "Java 后端");
        assertEquals("FAILED", service.reparseForAdmin(9L, 101L, "RULE"));

        when(accountWriteGuard.writable(9L)).thenReturn(true);
        when(jobMapper.updateParsedFields(anyLong(), anyLong(), any(), any(), any(), any(), any(),
                any(), any(), any())).thenReturn(0);
        assertEquals("FAILED", service.reparseForAdmin(9L, 101L, "RULE"));
    }

    @Test
    void parseSuccessToleratesLockReleaseFailure() {
        JobEntity job = job(101L);
        job.jdRaw = "JD";
        job.title = "标题";
        when(jobMapper.findById(9L, 101L)).thenReturn(job);
        when(redis.opsForValue()).thenReturn(valueOps);
        when(valueOps.setIfAbsent(anyString(), eq("1"), any(Duration.class))).thenReturn(true);
        when(redis.delete(anyString())).thenThrow(new RuntimeException("redis down"));
        when(accountWriteGuard.writable(9L)).thenReturn(true);
        when(desensitizeService.maskForUser(9L, "JD")).thenReturn("masked");
        when(aiGate.textAvailable(9L)).thenReturn(false);
        when(parseService.parse("masked", "标题"))
                .thenReturn(parseResult("Acme", "标题", null, List.of()));
        when(jobMapper.updateParsedFields(anyLong(), anyLong(), any(), any(), any(), any(), any(),
                any(), any(), any())).thenReturn(1);

        assertEquals("PARSED", service.reparseForAdmin(9L, 101L, "RULE"));
        verify(redis).delete("offerdesk:job:parse:9:101");
    }

    @Test
    void updateManualFieldsHonorsVersionAndChangedFields() {
        JobEntity job = job(101L);
        job.version = 2;
        job.company = "Old";
        job.title = "Title";
        job.city = "广州";
        job.salaryRange = "20K";
        job.jobFamily = "TECH";
        job.deadline = LocalDateTime.of(2026, 12, 31, 16, 0);
        when(jobMapper.findById(9L, 101L)).thenReturn(job);
        assertEquals(ErrorCode.VERSION_CONFLICT, assertThrows(BizException.class,
                () -> service.update(101L, new JobUpdateRequest(null, null, null, null, null, null, null)))
                .errorCode());
        assertEquals(ErrorCode.VERSION_CONFLICT, assertThrows(BizException.class,
                () -> service.update(101L, new JobUpdateRequest(null, null, null, null, null, null, 1)))
                .errorCode());

        JobUpdateResponse noChange = service.update(101L,
                new JobUpdateRequest(" Old ", "Title", "广州", "20K", null, "TECH", 2));
        assertEquals(2, noChange.version());
        assertTrue(noChange.changedFields().isEmpty());

        OffsetDateTime newDeadline = OffsetDateTime.of(2027, 1, 15, 0, 0, 0, 0, ZoneOffset.UTC);
        when(jobMapper.updateManualFields(eq(9L), eq(101L), eq("New Co"), eq("New Title"),
                eq("深圳"), eq("30K"), any(LocalDateTime.class), eq("DATA"), eq(2))).thenReturn(0);
        assertEquals(ErrorCode.VERSION_CONFLICT, assertThrows(BizException.class,
                () -> service.update(101L, new JobUpdateRequest(
                        "New Co", "New Title", "深圳", "30K", newDeadline, "DATA", 2))).errorCode());

        when(jobMapper.updateManualFields(eq(9L), eq(101L), eq("New Co"), eq("New Title"),
                eq("深圳"), eq("30K"), any(LocalDateTime.class), eq("DATA"), eq(2))).thenReturn(1);
        JobUpdateResponse updated = service.update(101L, new JobUpdateRequest(
                "New Co", "New Title", "深圳", "30K", newDeadline, "DATA", 2));

        assertEquals(3, updated.version());
        assertEquals(List.of("company", "title", "city", "salary_range", "job_family", "deadline"),
                updated.changedFields());
    }

    @Test
    void updateRequirementsAppliesAddUpdateDeleteAndTouchesVersion() {
        JobEntity job = job(101L);
        job.version = 1;
        when(jobMapper.findById(9L, 101L)).thenReturn(job);
        assertEquals(ErrorCode.VERSION_CONFLICT, assertThrows(BizException.class,
                () -> service.updateRequirements(101L, new RequirementOpsRequest(null, List.of())))
                .errorCode());

        when(requirementMapper.maxSortNo(9L, 101L)).thenReturn(2);
        RequirementEntity existingUpdate = requirement(20L, "旧内容");
        RequirementEntity existingDelete = requirement(21L, "待删除");
        when(requirementMapper.findById(9L, 101L, 20L)).thenReturn(existingUpdate);
        when(requirementMapper.findById(9L, 101L, 21L)).thenReturn(existingDelete);
        when(parseService.classifyRequirement("熟悉 Java")).thenReturn("SKILL");
        when(parseService.weightOf("熟悉 Java")).thenReturn(3);
        when(jobMapper.touchVersion(9L, 101L, 1)).thenReturn(1);
        when(requirementMapper.countByJob(9L, 101L)).thenReturn(5);

        String longContent = "a".repeat(600);
        RequirementOpsResponse response = service.updateRequirements(101L, new RequirementOpsRequest(1, List.of(
                new RequirementOpsRequest.RequirementOp("ADD", null, " 新增要求 ", null),
                new RequirementOpsRequest.RequirementOp("UPDATE", "20", "熟悉 Java", null),
                new RequirementOpsRequest.RequirementOp("DELETE", "21", null, null),
                new RequirementOpsRequest.RequirementOp("ADD", null, longContent, null))));

        assertEquals(2, response.version());
        assertEquals(5, response.requirements());
        verify(requirementMapper).updateContentAndMeta(9L, 101L, 20L, "熟悉 Java", "SKILL", 3);
        verify(requirementMapper).deleteById(9L, 101L, 21L);
        verify(jobMapper).touchVersion(9L, 101L, 1);
        verify(jobCapabilityExtractionService).extract(9L, 101L);
        ArgumentCaptor<RequirementEntity> inserted = ArgumentCaptor.forClass(RequirementEntity.class);
        verify(requirementMapper, times(2)).insertOne(inserted.capture());
        assertEquals("新增要求", inserted.getAllValues().get(0).content);
        assertEquals(3, inserted.getAllValues().get(0).sortNo);
        assertEquals(512, inserted.getAllValues().get(1).content.length());
        assertEquals(4, inserted.getAllValues().get(1).sortNo);
    }

    @Test
    void updateRequirementsSupportsSplitMergeAndRejectsInvalidOps() {
        JobEntity job = job(101L);
        job.version = 1;
        when(jobMapper.findById(9L, 101L)).thenReturn(job);
        when(requirementMapper.maxSortNo(9L, 101L)).thenReturn(3);
        RequirementEntity splitSource = requirement(30L, "本科及以上；熟悉 Java；掌握 MySQL");
        when(requirementMapper.findById(9L, 101L, 30L)).thenReturn(splitSource);
        when(jobMapper.touchVersion(9L, 101L, 1)).thenReturn(1);

        RequirementOpsResponse split = service.updateRequirements(101L, new RequirementOpsRequest(1, List.of(
                new RequirementOpsRequest.RequirementOp("SPLIT", "30", null, null))));

        assertEquals(2, split.version());
        verify(requirementMapper).deleteById(9L, 101L, 30L);
        ArgumentCaptor<RequirementEntity> inserted = ArgumentCaptor.forClass(RequirementEntity.class);
        verify(requirementMapper, times(3)).insertOne(inserted.capture());
        assertEquals("本科及以上", inserted.getAllValues().get(0).content);
        assertEquals(4, inserted.getAllValues().get(0).sortNo);
        assertEquals("掌握 MySQL", inserted.getAllValues().get(2).content);
        assertEquals(6, inserted.getAllValues().get(2).sortNo);

        RequirementEntity singleSource = requirement(31L, "单条要求");
        when(requirementMapper.findById(9L, 101L, 31L)).thenReturn(singleSource);
        when(parseService.classifyRequirement("单条要求")).thenReturn("OTHER");
        when(parseService.weightOf("单条要求")).thenReturn(1);
        service.updateRequirements(101L, new RequirementOpsRequest(1, List.of(
                new RequirementOpsRequest.RequirementOp("SPLIT", "31", null, null))));
        verify(requirementMapper).updateContentAndMeta(9L, 101L, 31L, "单条要求", "OTHER", 1);

        when(requirementMapper.findById(9L, 101L, 32L)).thenReturn(requirement(32L, "第一条"));
        when(requirementMapper.findById(9L, 101L, 33L)).thenReturn(requirement(33L, "第二条"));
        service.updateRequirements(101L, new RequirementOpsRequest(1, List.of(
                new RequirementOpsRequest.RequirementOp("MERGE", null, null, List.of("32", "33")))));
        verify(requirementMapper).deleteById(9L, 101L, 32L);
        verify(requirementMapper).deleteById(9L, 101L, 33L);
        verify(requirementMapper, atLeastOnce()).insertOne(inserted.capture());
        assertEquals("第一条；第二条", inserted.getValue().content);

        assertEquals(ErrorCode.INVALID_PARAM, assertThrows(BizException.class,
                () -> service.updateRequirements(101L, new RequirementOpsRequest(1, List.of(
                        new RequirementOpsRequest.RequirementOp("ADD", null, " ", null))))).errorCode());
        assertEquals(ErrorCode.INVALID_PARAM, assertThrows(BizException.class,
                () -> service.updateRequirements(101L, new RequirementOpsRequest(1, List.of(
                        new RequirementOpsRequest.RequirementOp("UNKNOWN", null, null, null))))).errorCode());
        assertEquals(ErrorCode.INVALID_PARAM, assertThrows(BizException.class,
                () -> service.updateRequirements(101L, new RequirementOpsRequest(1, List.of(
                        new RequirementOpsRequest.RequirementOp("MERGE", null, null, List.of("32"))))))
                .errorCode());
        assertEquals(ErrorCode.INVALID_PARAM, assertThrows(BizException.class,
                () -> service.updateRequirements(101L, new RequirementOpsRequest(1, List.of(
                        new RequirementOpsRequest.RequirementOp("DELETE", "bad", null, null)))))
                .errorCode());

        when(requirementMapper.findById(9L, 101L, 99L)).thenReturn(null);
        assertEquals(ErrorCode.NOT_FOUND, assertThrows(BizException.class,
                () -> service.updateRequirements(101L, new RequirementOpsRequest(1, List.of(
                        new RequirementOpsRequest.RequirementOp("UPDATE", "99", "内容", null)))))
                .errorCode());

        when(jobMapper.touchVersion(9L, 101L, 1)).thenReturn(0);
        assertEquals(ErrorCode.VERSION_CONFLICT, assertThrows(BizException.class,
                () -> service.updateRequirements(101L, new RequirementOpsRequest(1, List.of(
                        new RequirementOpsRequest.RequirementOp("UPDATE", "30", "新内容", null)))))
                .errorCode());
    }

    private static JobEntity job(long id) {
        JobEntity job = new JobEntity();
        job.id = id;
        job.userId = 9L;
        job.company = "Acme";
        job.title = "Java 后端";
        job.city = "广州";
        job.salaryRange = "20-30K";
        job.jobFamily = "TECH";
        job.jdRaw = "JD Raw";
        job.dedupeHash = "hash";
        job.decision = "STASHED";
        job.parseStatus = "PARSED";
        job.parseEngine = "RULE";
        job.version = 1;
        job.createdAt = LocalDateTime.of(2026, 12, 17, 9, 0);
        job.updatedAt = LocalDateTime.of(2026, 12, 17, 9, 0);
        return job;
    }

    private static RequirementEntity requirement(long id, String content) {
        RequirementEntity entity = new RequirementEntity();
        entity.id = id;
        entity.userId = 9L;
        entity.jobId = 101L;
        entity.content = content;
        entity.reqType = "OTHER";
        entity.weight = 1;
        return entity;
    }

    private static JobParseService.ParseResult parseResult(String company, String title, String city,
            List<JobParseService.ParsedRequirement> requirements) {
        return new JobParseService.ParseResult(company, title, city, "20-30K", null,
                "TECH", new BigDecimal("0.85"), requirements);
    }
}
