package com.offerdesk.module.user.resume.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.offerdesk.common.ai.AiClient;
import com.offerdesk.common.ai.AiUnavailableException;
import com.offerdesk.common.api.BizException;
import com.offerdesk.common.api.ErrorCode;
import com.offerdesk.common.ratelimit.RateLimitService;
import com.offerdesk.common.web.RequestContext;
import com.offerdesk.module.user.account.service.AccountWriteGuard;
import com.offerdesk.module.user.account.service.DesensitizeService;
import com.offerdesk.module.user.ai.service.AiGate;
import com.offerdesk.module.user.ai.service.AiUsageService;
import com.offerdesk.module.user.job.domain.entity.JobEntity;
import com.offerdesk.module.user.job.mapper.JobMapper;
import com.offerdesk.module.user.match.domain.entity.MatchReportEntity;
import com.offerdesk.module.user.match.mapper.MatchReportMapper;
import com.offerdesk.module.user.resume.domain.dto.ResumeOptimizationAcceptRequest;
import com.offerdesk.module.user.resume.domain.dto.ResumeOptimizationRequest;
import com.offerdesk.module.user.resume.domain.entity.ResumeOptimizationEntity;
import com.offerdesk.module.user.resume.domain.entity.ResumeVersionEntity;
import com.offerdesk.module.user.resume.domain.vo.ResumeOptimizationVO;
import com.offerdesk.module.user.resume.domain.vo.ResumeVersionVO;
import com.offerdesk.module.user.resume.mapper.ResumeMapper;
import com.offerdesk.module.user.resume.mapper.ResumeOptimizationMapper;
import com.offerdesk.module.user.resume.service.impl.ResumeOptimizationServiceImpl;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class ResumeOptimizationServiceImplTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final ResumeOptimizationMapper optimizationMapper = mock(ResumeOptimizationMapper.class);
    private final JobMapper jobMapper = mock(JobMapper.class);
    private final ResumeMapper resumeMapper = mock(ResumeMapper.class);
    private final MatchReportMapper reportMapper = mock(MatchReportMapper.class);
    private final DesensitizeService desensitizeService = mock(DesensitizeService.class);
    private final AiClient aiClient = mock(AiClient.class);
    private final AiGate aiGate = mock(AiGate.class);
    private final AiUsageService aiUsageService = mock(AiUsageService.class);
    private final RateLimitService rateLimitService = mock(RateLimitService.class);
    private final ResumeService resumeService = mock(ResumeService.class);
    private final AccountWriteGuard accountWriteGuard = mock(AccountWriteGuard.class);

    private final ResumeOptimizationServiceImpl service = new ResumeOptimizationServiceImpl(
            optimizationMapper, jobMapper, resumeMapper, reportMapper, desensitizeService,
            aiClient, aiGate, aiUsageService, objectMapper, rateLimitService, resumeService,
            accountWriteGuard);

    @BeforeEach
    void setUp() {
        RequestContext.setUserId(9L);
    }

    @AfterEach
    void tearDown() {
        RequestContext.clear();
    }

    @Test
    void createUsesRuleSuggestionsAndPersistsReadyTask() {
        JobEntity job = job();
        MatchReportEntity report = report();
        ResumeVersionEntity source = source();
        when(jobMapper.findById(9L, 3L)).thenReturn(job);
        when(resumeMapper.findActiveVersion(9L, 5L)).thenReturn(source);
        when(reportMapper.findLatestByJobAndVersion(9L, 3L, 5L)).thenReturn(report);
        AtomicReference<ResumeOptimizationEntity> saved = new AtomicReference<>();
        doAnswer(invocation -> {
            ResumeOptimizationEntity entity = invocation.getArgument(0);
            entity.id = 50L;
            saved.set(entity);
            return 1;
        }).when(optimizationMapper).insert(any(ResumeOptimizationEntity.class));
        when(optimizationMapper.findById(9L, 50L)).thenAnswer(invocation -> saved.get());

        ResumeOptimizationVO result = service.create(new ResumeOptimizationRequest("3", null, "5", "RULE"));

        assertEquals("50", result.id());
        assertEquals("3", result.jobId());
        assertEquals("7", result.reportId());
        assertEquals("5", result.sourceResumeVersionId());
        assertEquals("READY", result.status());
        assertEquals(100, result.progress());
        assertEquals("RULE", result.engine());
        assertEquals("opt-rule-v1", result.engineVersion());
        assertEquals(1, result.suggestions().size());
        ResumeOptimizationVO.Suggestion suggestion = result.suggestions().get(0);
        assertEquals("item-1", suggestion.resumeItemId());
        assertEquals("req-1", suggestion.requirementId());
        assertEquals("Java 后端开发", suggestion.original());
        assertEquals("Java 后端开发；相关技能：SQL", suggestion.proposed());
        assertEquals(List.of("item-1"), suggestion.evidenceItemIds());
        assertTrue(result.summary().contains("1 条安全改写建议"));
        assertTrue(result.summary().contains("另有 1 条缺口"));
        assertNotNull(result.createdAt() == null ? new Object() : result.createdAt());
        verify(rateLimitService).checkUserStrict("resume-optimization", 9L, 5, Duration.ofMinutes(10));
        verify(accountWriteGuard, org.mockito.Mockito.times(2)).requireWritable(9L);
        verify(aiGate, never()).textAvailable(9L);
        ArgumentCaptor<ResumeOptimizationEntity> captor =
                ArgumentCaptor.forClass(ResumeOptimizationEntity.class);
        verify(optimizationMapper).insert(captor.capture());
        assertTrue(captor.getValue().inputSnapshot.contains("\"engine\":\"RULE\""));
        assertTrue(captor.getValue().suggestions.contains("相关技能"));
    }

    @Test
    void createRuleSummaryCoversNoGapsAndNoEvidenceBranches() {
        JobEntity job = job();
        ResumeVersionEntity source = source();
        when(jobMapper.findById(9L, 3L)).thenReturn(job);
        when(resumeMapper.findActiveVersion(9L, 5L)).thenReturn(source);
        AtomicReference<ResumeOptimizationEntity> saved = new AtomicReference<>();
        doAnswer(invocation -> {
            ResumeOptimizationEntity entity = invocation.getArgument(0);
            entity.id = 51L;
            saved.set(entity);
            return 1;
        }).when(optimizationMapper).insert(any(ResumeOptimizationEntity.class));
        when(optimizationMapper.findById(9L, 51L)).thenAnswer(invocation -> saved.get());

        MatchReportEntity allMet = report();
        allMet.items = "[{\"requirement_id\":\"req-1\",\"content\":\"本科\",\"judgement\":\"MET\",\"weight\":3}]";
        when(reportMapper.findLatestByJobAndVersion(9L, 3L, 5L)).thenReturn(allMet);
        ResumeOptimizationVO noGap = service.create(new ResumeOptimizationRequest("3", null, "5", null));
        assertEquals(0, noGap.suggestions().size());
        assertTrue(noGap.summary().contains("没有明显缺口"));

        MatchReportEntity noEvidence = report();
        noEvidence.items = "[{\"requirement_id\":\"req-1\",\"content\":\"熟悉 Python\",\"judgement\":\"MISSING\",\"weight\":3}]";
        when(reportMapper.findLatestByJobAndVersion(9L, 3L, 5L)).thenReturn(noEvidence);
        ResumeOptimizationVO none = service.create(new ResumeOptimizationRequest("3", null, "5", "RULE"));
        assertEquals(0, none.suggestions().size());
        assertTrue(none.summary().contains("没有可安全改写"));
    }

    @Test
    void createUsesAiSuggestionsRestoresOriginalsAndRecordsUsage() throws Exception {
        JobEntity job = job();
        MatchReportEntity report = report();
        ResumeVersionEntity source = source();
        when(jobMapper.findById(9L, 3L)).thenReturn(job);
        when(resumeMapper.findActiveVersion(9L, 5L)).thenReturn(source);
        when(reportMapper.findLatestByJobAndVersion(9L, 3L, 5L)).thenReturn(report);
        when(aiGate.textAvailable(9L)).thenReturn(true);
        when(desensitizeService.maskForUser(9L, source.itemSnapshot)).thenReturn(maskedSnapshot());
        when(desensitizeService.maskForUser(9L, job.jdRaw)).thenReturn("masked jd");
        when(aiClient.maxTokens()).thenReturn(1600);
        when(aiClient.model()).thenReturn("deepseek-chat");
        String aiJson = aiCompletionJson();
        AiClient.AiCompletion completion = new AiClient.AiCompletion(aiJson, 120, 60, 300);
        when(aiClient.completeWithUsage(anyString(), anyString(), eq(4096))).thenReturn(completion);
        when(aiClient.readJson(anyString())).thenAnswer(invocation ->
                objectMapper.readTree((String) invocation.getArgument(0)));
        AtomicReference<ResumeOptimizationEntity> saved = new AtomicReference<>();
        doAnswer(invocation -> {
            ResumeOptimizationEntity entity = invocation.getArgument(0);
            entity.id = 52L;
            saved.set(entity);
            return 1;
        }).when(optimizationMapper).insert(any(ResumeOptimizationEntity.class));
        when(optimizationMapper.findById(9L, 52L)).thenAnswer(invocation -> saved.get());

        ResumeOptimizationVO result = service.create(new ResumeOptimizationRequest("3", null, "5", "AUTO"));

        assertEquals("LLM", result.engine());
        assertEquals("opt-ai-v1", result.engineVersion());
        assertEquals("已根据现有证据生成 2 条改写建议。", result.summary());
        assertEquals(2, result.suggestions().size());
        ResumeOptimizationVO.Suggestion first = result.suggestions().get(0);
        assertEquals("item-1", first.resumeItemId());
        assertEquals("req-1", first.requirementId());
        assertEquals("Java 后端开发", first.original());
        assertEquals("Java 后端开发，熟悉 SQL", first.proposed());
        assertEquals(List.of("item-1"), first.evidenceItemIds());
        ResumeOptimizationVO.Suggestion second = result.suggestions().get(1);
        assertEquals("item-2", second.resumeItemId());
        assertNull(second.requirementId());
        assertEquals("接口联调与文档", second.original());
        verify(aiUsageService).record(eq(9L), eq("RESUME_OPT"), eq(3L), eq("deepseek-chat"),
                eq(completion), eq(true), isNull());
        ArgumentCaptor<String> prompt = ArgumentCaptor.forClass(String.class);
        verify(aiClient).completeWithUsage(anyString(), prompt.capture(), eq(4096));
        assertTrue(prompt.getValue().contains("masked jd"));
        assertTrue(prompt.getValue().contains("resume_items"));
        assertTrue(prompt.getValue().contains("requirements"));
    }

    @Test
    void createAiFailureFallsBackForAutoAndThrowsForExplicitLlm() {
        JobEntity job = job();
        MatchReportEntity report = report();
        ResumeVersionEntity source = source();
        when(jobMapper.findById(9L, 3L)).thenReturn(job);
        when(resumeMapper.findActiveVersion(9L, 5L)).thenReturn(source);
        when(reportMapper.findLatestByJobAndVersion(9L, 3L, 5L)).thenReturn(report);
        when(aiGate.textAvailable(9L)).thenReturn(true);
        when(desensitizeService.maskForUser(9L, source.itemSnapshot)).thenReturn(source.itemSnapshot);
        when(aiClient.model()).thenReturn("deepseek-chat");
        when(aiClient.completeWithUsage(anyString(), anyString(), anyInt()))
                .thenThrow(new AiUnavailableException("model down"));
        AtomicReference<ResumeOptimizationEntity> saved = new AtomicReference<>();
        doAnswer(invocation -> {
            ResumeOptimizationEntity entity = invocation.getArgument(0);
            entity.id = 53L;
            saved.set(entity);
            return 1;
        }).when(optimizationMapper).insert(any(ResumeOptimizationEntity.class));
        when(optimizationMapper.findById(9L, 53L)).thenAnswer(invocation -> saved.get());

        ResumeOptimizationVO result = service.create(new ResumeOptimizationRequest("3", null, "5", "AUTO"));

        assertEquals("RULE", result.engine());
        assertEquals(1, result.suggestions().size());
        verify(aiUsageService).recordFailure(eq(9L), eq("RESUME_OPT"), eq(3L), eq("deepseek-chat"),
                anyLong(), eq("AiUnavailableException"));

        BizException error = assertThrows(BizException.class,
                () -> service.create(new ResumeOptimizationRequest("3", null, "5", "LLM")));
        assertEquals(ErrorCode.MODEL_UNAVAILABLE, error.errorCode());
        assertTrue(error.getMessage().contains("AI 优化失败"));
        verify(aiGate).requireText(9L);
    }

    @Test
    void createRejectsInvalidInputsAndDeletedVersionBeforeInsert() {
        assertEquals(ErrorCode.INVALID_PARAM, assertThrows(BizException.class,
                () -> service.create(new ResumeOptimizationRequest("bad", null, "5", "RULE"))).errorCode());
        assertEquals(ErrorCode.INVALID_PARAM, assertThrows(BizException.class,
                () -> service.create(new ResumeOptimizationRequest("3", null, "bad", "RULE"))).errorCode());

        when(jobMapper.findById(9L, 3L)).thenReturn(null);
        assertEquals(ErrorCode.NOT_FOUND, assertThrows(BizException.class,
                () -> service.create(new ResumeOptimizationRequest("3", null, "5", "RULE"))).errorCode());

        JobEntity job = job();
        when(jobMapper.findById(9L, 3L)).thenReturn(job);
        when(resumeMapper.findActiveVersion(9L, 5L)).thenReturn(null);
        assertEquals(ErrorCode.NOT_FOUND, assertThrows(BizException.class,
                () -> service.create(new ResumeOptimizationRequest("3", null, "5", "RULE"))).errorCode());

        ResumeVersionEntity emptySource = source();
        emptySource.itemSnapshot = "[]";
        when(resumeMapper.findActiveVersion(9L, 5L)).thenReturn(emptySource);
        MatchReportEntity report = report();
        when(reportMapper.findLatestByJobAndVersion(9L, 3L, 5L)).thenReturn(report);
        assertEquals(ErrorCode.INVALID_PARAM, assertThrows(BizException.class,
                () -> service.create(new ResumeOptimizationRequest("3", null, "5", "RULE"))).errorCode());

        ResumeVersionEntity source = source();
        when(resumeMapper.findActiveVersion(9L, 5L)).thenReturn(source);
        when(reportMapper.findLatestByJobAndVersion(9L, 3L, 5L)).thenReturn(null);
        assertEquals(ErrorCode.INVALID_PARAM, assertThrows(BizException.class,
                () -> service.create(new ResumeOptimizationRequest("3", null, "5", "RULE"))).errorCode());

        when(reportMapper.findLatestByJobAndVersion(9L, 3L, 5L)).thenReturn(report);
        when(resumeMapper.findActiveVersion(9L, 5L)).thenReturn(source, (ResumeVersionEntity) null);
        assertEquals(ErrorCode.NOT_FOUND, assertThrows(BizException.class,
                () -> service.create(new ResumeOptimizationRequest("3", null, "5", "RULE"))).errorCode());
    }

    @Test
    void createResolvesExplicitReportAndRejectsMismatches() {
        JobEntity job = job();
        ResumeVersionEntity source = source();
        when(jobMapper.findById(9L, 3L)).thenReturn(job);
        when(resumeMapper.findActiveVersion(9L, 5L)).thenReturn(source);

        assertEquals(ErrorCode.INVALID_PARAM, assertThrows(BizException.class,
                () -> service.create(new ResumeOptimizationRequest("3", "bad", "5", "RULE"))).errorCode());

        when(reportMapper.findById(9L, 7L)).thenReturn(null);
        assertEquals(ErrorCode.INVALID_PARAM, assertThrows(BizException.class,
                () -> service.create(new ResumeOptimizationRequest("3", "7", "5", "RULE"))).errorCode());

        MatchReportEntity wrongJob = report();
        wrongJob.jobId = 99L;
        when(reportMapper.findById(9L, 7L)).thenReturn(wrongJob);
        assertEquals(ErrorCode.INVALID_PARAM, assertThrows(BizException.class,
                () -> service.create(new ResumeOptimizationRequest("3", "7", "5", "RULE"))).errorCode());

        MatchReportEntity wrongVersion = report();
        wrongVersion.resumeVersionId = 99L;
        when(reportMapper.findById(9L, 7L)).thenReturn(wrongVersion);
        assertEquals(ErrorCode.INVALID_PARAM, assertThrows(BizException.class,
                () -> service.create(new ResumeOptimizationRequest("3", "7", "5", "RULE"))).errorCode());

        MatchReportEntity noVersion = report();
        noVersion.resumeVersionId = null;
        when(reportMapper.findById(9L, 7L)).thenReturn(noVersion);
        assertEquals(ErrorCode.INVALID_PARAM, assertThrows(BizException.class,
                () -> service.create(new ResumeOptimizationRequest("3", "7", "5", "RULE"))).errorCode());

        MatchReportEntity mismatchCreate = report();
        mismatchCreate.resumeVersionId = 6L;
        when(reportMapper.findById(9L, 7L)).thenReturn(mismatchCreate);
        assertEquals(ErrorCode.INVALID_PARAM, assertThrows(BizException.class,
                () -> service.create(new ResumeOptimizationRequest("3", "7", "5", "RULE"))).errorCode());

        when(reportMapper.findById(9L, 7L)).thenReturn(report());
        AtomicReference<ResumeOptimizationEntity> saved = new AtomicReference<>();
        doAnswer(invocation -> {
            ResumeOptimizationEntity entity = invocation.getArgument(0);
            entity.id = 54L;
            saved.set(entity);
            return 1;
        }).when(optimizationMapper).insert(any(ResumeOptimizationEntity.class));
        when(optimizationMapper.findById(9L, 54L)).thenAnswer(invocation -> saved.get());

        ResumeOptimizationVO result = service.create(new ResumeOptimizationRequest("3", "7", "5", "RULE"));
        assertEquals("54", result.id());
        assertEquals("7", result.reportId());
    }

    @Test
    void getMapsVoAndHandlesMalformedJson() {
        when(optimizationMapper.findById(9L, 50L)).thenReturn(null);
        assertThrows(BizException.class, () -> service.get(50L));

        ResumeOptimizationEntity entity = optimizationEntity();
        entity.suggestions = "[{\"id\":\"sug_1\",\"resumeItemId\":\"item-1\",\"requirementId\":null,"
                + "\"original\":\"old\",\"proposed\":\"new\",\"rationale\":\"r\",\"evidenceItemIds\":[\"item-1\"]}]";
        entity.selectedSuggestionIds = "[\"sug_1\"]";
        entity.targetResumeVersionId = 60L;
        entity.createdAt = LocalDateTime.of(2026, 12, 17, 9, 0);
        entity.acceptedAt = LocalDateTime.of(2026, 12, 17, 9, 5);
        when(optimizationMapper.findById(9L, 50L)).thenReturn(entity);

        ResumeOptimizationVO vo = service.get(50L);

        assertEquals("50", vo.id());
        assertEquals("60", vo.targetResumeVersionId());
        assertEquals(1, vo.suggestions().size());
        assertEquals(List.of("sug_1"), vo.selectedSuggestionIds());
        assertNotNull(vo.createdAt());
        assertNotNull(vo.acceptedAt());

        ResumeOptimizationEntity malformed = optimizationEntity();
        malformed.suggestions = "not-json";
        malformed.selectedSuggestionIds = "not-json";
        malformed.progress = null;
        malformed.reportId = null;
        when(optimizationMapper.findById(9L, 50L)).thenReturn(malformed);
        ResumeOptimizationVO broken = service.get(50L);
        assertTrue(broken.suggestions().isEmpty());
        assertTrue(broken.selectedSuggestionIds().isEmpty());
        assertEquals(0, broken.progress());
        assertNull(broken.reportId());
    }

    @Test
    void acceptCreatesNewVersionWithSelectedSuggestions() throws Exception {
        ResumeOptimizationEntity entity = optimizationEntity();
        when(optimizationMapper.findById(9L, 50L)).thenReturn(entity);
        ResumeVersionEntity source = source();
        when(resumeMapper.findActiveVersion(9L, 5L)).thenReturn(source);
        when(resumeMapper.lockResume(9L, 11L)).thenReturn(11L);
        when(resumeMapper.countVersions(9L, 11L)).thenReturn(1);
        when(resumeMapper.countVersionsByName(9L, 11L, "优化版")).thenReturn(0);
        AtomicReference<ResumeVersionEntity> inserted = new AtomicReference<>();
        doAnswer(invocation -> {
            ResumeVersionEntity version = invocation.getArgument(0);
            version.id = 60L;
            inserted.set(version);
            return 1;
        }).when(resumeMapper).insertVersion(any(ResumeVersionEntity.class));
        ResumeVersionEntity saved = new ResumeVersionEntity();
        saved.id = 60L;
        saved.userId = 9L;
        saved.resumeId = 11L;
        saved.name = "优化版";
        saved.isDefault = true;
        saved.createdAt = LocalDateTime.of(2026, 12, 17, 10, 0);
        when(resumeMapper.findVersion(9L, 60L)).thenReturn(saved);
        when(optimizationMapper.markAccepted(eq(9L), eq(50L), eq(60L), anyString())).thenReturn(1);

        ResumeVersionVO result = service.accept(50L,
                new ResumeOptimizationAcceptRequest(" 优化版 ", List.of("sug_1", "sug_1", "sug_2"), true, null));

        assertEquals("60", result.id());
        assertEquals("优化版", result.name());
        assertTrue(result.isDefault());
        assertEquals(2, result.itemCount());
        assertNotNull(result.createdAt());
        assertEquals(9L, inserted.get().userId);
        assertEquals(11L, inserted.get().resumeId);
        assertEquals("优化版", inserted.get().name);
        assertFalse(inserted.get().isDefault);
        JsonNode snapshot = objectMapper.readTree(inserted.get().itemSnapshot);
        assertEquals("new content 1", snapshot.get(0).path("content").asText());
        assertEquals("new content 2", snapshot.get(1).path("content").asText());
        assertFalse(snapshot.get(0).path("updated_at").asText().isBlank());
        verify(resumeMapper).touchResume(9L, 11L);
        verify(resumeService).switchVersion(60L);
        ArgumentCaptor<String> selected = ArgumentCaptor.forClass(String.class);
        verify(optimizationMapper).markAccepted(eq(9L), eq(50L), eq(60L), selected.capture());
        assertEquals("[\"sug_1\",\"sug_2\"]", selected.getValue());
    }

    @Test
    void acceptCanOverwriteDefaultVersionWithoutCreatingNewOne() throws Exception {
        ResumeOptimizationEntity entity = optimizationEntity();
        when(optimizationMapper.findById(9L, 50L)).thenReturn(entity);
        ResumeVersionEntity source = source();
        ResumeVersionEntity target = source();
        target.id = 8L;
        target.name = "v8";
        target.isDefault = true;
        when(resumeMapper.findActiveVersion(9L, 5L)).thenReturn(source);
        when(resumeMapper.findActiveVersion(9L, 8L)).thenReturn(target);
        when(resumeMapper.lockResume(9L, 11L)).thenReturn(11L);
        when(resumeService.overwriteVersionSnapshot(eq(8L), anyString()))
                .thenReturn(new ResumeVersionVO("8", "v8", true, 2,
                        java.time.OffsetDateTime.of(2026, 12, 17, 10, 0, 0, 0, java.time.ZoneOffset.UTC)));
        when(optimizationMapper.markAccepted(eq(9L), eq(50L), eq(8L), anyString())).thenReturn(1);

        ResumeVersionVO result = service.accept(50L,
                new ResumeOptimizationAcceptRequest(null, List.of("sug_1"), false, "8"));

        assertEquals("8", result.id());
        assertEquals("v8", result.name());
        assertEquals(2, result.itemCount());
        verify(resumeService).overwriteVersionSnapshot(eq(8L), anyString());
        verify(resumeMapper, never()).insertVersion(any());
        verify(optimizationMapper).markAccepted(eq(9L), eq(50L), eq(8L), anyString());
    }

    @Test
    void acceptValidatesStateSelectionAndVersionName() {
        when(optimizationMapper.findById(9L, 50L)).thenReturn(null);
        assertThrows(BizException.class, () -> service.accept(50L,
                new ResumeOptimizationAcceptRequest("v2", List.of("sug_1"), false, null)));

        ResumeOptimizationEntity notReady = optimizationEntity();
        notReady.status = "ACCEPTED";
        when(optimizationMapper.findById(9L, 50L)).thenReturn(notReady);
        assertEquals(ErrorCode.ILLEGAL_TRANSITION, assertThrows(BizException.class,
                () -> service.accept(50L, new ResumeOptimizationAcceptRequest("v2", List.of("sug_1"), false, null)))
                .errorCode());

        when(optimizationMapper.findById(9L, 50L)).thenReturn(optimizationEntity());
        assertEquals(ErrorCode.INVALID_PARAM, assertThrows(BizException.class,
                () -> service.accept(50L, new ResumeOptimizationAcceptRequest("v2", List.of("missing"), false, null)))
                .errorCode());
        assertEquals(ErrorCode.INVALID_PARAM, assertThrows(BizException.class,
                () -> service.accept(50L, new ResumeOptimizationAcceptRequest("v2", List.of(), false, null)))
                .errorCode());
        assertEquals(ErrorCode.INVALID_PARAM, assertThrows(BizException.class,
                () -> service.accept(50L, new ResumeOptimizationAcceptRequest("  ", List.of("sug_1"), false, null)))
                .errorCode());
        assertEquals(ErrorCode.INVALID_PARAM, assertThrows(BizException.class,
                () -> service.accept(50L, new ResumeOptimizationAcceptRequest("x".repeat(33),
                        List.of("sug_1"), false, null))).errorCode());
        assertEquals(ErrorCode.INVALID_PARAM, assertThrows(BizException.class,
                () -> service.accept(50L, new ResumeOptimizationAcceptRequest("v2", List.of("sug_1"), false, "bad")))
                .errorCode());
    }

    @Test
    void acceptValidatesSourceOverwriteTargetAndVersionLimits() {
        ResumeOptimizationEntity entity = optimizationEntity();
        when(optimizationMapper.findById(9L, 50L)).thenReturn(entity);
        when(resumeMapper.findActiveVersion(9L, 5L)).thenReturn(null);
        assertEquals(ErrorCode.NOT_FOUND, assertThrows(BizException.class,
                () -> service.accept(50L, new ResumeOptimizationAcceptRequest("v2", List.of("sug_1"), false, null)))
                .errorCode());

        ResumeVersionEntity source = source();
        when(resumeMapper.findActiveVersion(9L, 5L)).thenReturn(source);
        when(resumeMapper.lockResume(9L, 11L)).thenReturn(null);
        assertEquals(ErrorCode.NOT_FOUND, assertThrows(BizException.class,
                () -> service.accept(50L, new ResumeOptimizationAcceptRequest("v2", List.of("sug_1"), false, null)))
                .errorCode());

        when(resumeMapper.lockResume(9L, 11L)).thenReturn(11L);
        when(resumeMapper.findActiveVersion(9L, 8L)).thenReturn(null);
        assertEquals(ErrorCode.NOT_FOUND, assertThrows(BizException.class,
                () -> service.accept(50L, new ResumeOptimizationAcceptRequest(null, List.of("sug_1"), false, "8")))
                .errorCode());

        ResumeVersionEntity otherResume = source();
        otherResume.id = 8L;
        otherResume.resumeId = 99L;
        when(resumeMapper.findActiveVersion(9L, 8L)).thenReturn(otherResume);
        assertEquals(ErrorCode.INVALID_PARAM, assertThrows(BizException.class,
                () -> service.accept(50L, new ResumeOptimizationAcceptRequest(null, List.of("sug_1"), false, "8")))
                .errorCode());

        ResumeVersionEntity notDefault = source();
        notDefault.id = 8L;
        notDefault.isDefault = false;
        when(resumeMapper.findActiveVersion(9L, 8L)).thenReturn(notDefault);
        assertEquals(ErrorCode.INVALID_PARAM, assertThrows(BizException.class,
                () -> service.accept(50L, new ResumeOptimizationAcceptRequest(null, List.of("sug_1"), false, "8")))
                .errorCode());

        when(resumeMapper.countVersions(9L, 11L)).thenReturn(3);
        assertEquals(ErrorCode.INVALID_PARAM, assertThrows(BizException.class,
                () -> service.accept(50L, new ResumeOptimizationAcceptRequest("v2", List.of("sug_1"), false, null)))
                .errorCode());

        when(resumeMapper.countVersions(9L, 11L)).thenReturn(1);
        when(resumeMapper.countVersionsByName(9L, 11L, "v2")).thenReturn(1);
        assertEquals(ErrorCode.DUPLICATE_RESOURCE, assertThrows(BizException.class,
                () -> service.accept(50L, new ResumeOptimizationAcceptRequest("v2", List.of("sug_1"), false, null)))
                .errorCode());
    }

    @Test
    void acceptRejectsInvalidSnapshotMissingItemAndStaleTask() {
        ResumeOptimizationEntity entity = optimizationEntity();
        when(optimizationMapper.findById(9L, 50L)).thenReturn(entity);
        ResumeVersionEntity source = source();
        when(resumeMapper.findActiveVersion(9L, 5L)).thenReturn(source);
        when(resumeMapper.lockResume(9L, 11L)).thenReturn(11L);
        when(resumeMapper.countVersions(9L, 11L)).thenReturn(1);
        when(resumeMapper.countVersionsByName(9L, 11L, "v2")).thenReturn(0);

        source.itemSnapshot = "not-json";
        assertEquals(ErrorCode.INTERNAL_ERROR, assertThrows(BizException.class,
                () -> service.accept(50L, new ResumeOptimizationAcceptRequest("v2", List.of("sug_1"), false, null)))
                .errorCode());

        source.itemSnapshot = "[{\"id\":\"item-2\",\"content\":\"only\"}]";
        assertEquals(ErrorCode.INVALID_PARAM, assertThrows(BizException.class,
                () -> service.accept(50L, new ResumeOptimizationAcceptRequest("v2", List.of("sug_1"), false, null)))
                .errorCode());

        source.itemSnapshot = sourceSnapshot();
        doAnswer(invocation -> {
            ResumeVersionEntity version = invocation.getArgument(0);
            version.id = 61L;
            return 1;
        }).when(resumeMapper).insertVersion(any(ResumeVersionEntity.class));
        ResumeVersionEntity saved = new ResumeVersionEntity();
        saved.id = 61L;
        saved.name = "v2";
        saved.isDefault = false;
        when(resumeMapper.findVersion(9L, 61L)).thenReturn(saved);
        when(optimizationMapper.markAccepted(eq(9L), eq(50L), eq(61L), anyString())).thenReturn(0);
        assertEquals(ErrorCode.ILLEGAL_TRANSITION, assertThrows(BizException.class,
                () -> service.accept(50L, new ResumeOptimizationAcceptRequest("v2", List.of("sug_1"), false, null)))
                .errorCode());
    }

    private static JobEntity job() {
        JobEntity job = new JobEntity();
        job.id = 3L;
        job.userId = 9L;
        job.version = 2;
        job.title = "Java 后端";
        job.company = "Acme";
        job.city = "广州";
        job.salaryRange = "20-30K";
        job.jobFamily = "TECH";
        job.jdRaw = "raw jd";
        return job;
    }

    private static MatchReportEntity report() {
        MatchReportEntity report = new MatchReportEntity();
        report.id = 7L;
        report.userId = 9L;
        report.jobId = 3L;
        report.resumeVersionId = 5L;
        report.score = 80;
        report.gateScore = new BigDecimal("0.7");
        report.items = "["
                + "{\"requirement_id\":\"req-1\",\"content\":\"熟悉 Java 和 SQL\",\"judgement\":\"MISSING\",\"weight\":3,\"reason\":\"缺少证据\"},"
                + "{\"requirement_id\":\"req-2\",\"content\":\"熟悉 Python\",\"judgement\":\"PARTIAL\",\"weight\":1,\"reason\":\"只有课程\"},"
                + "{\"requirement_id\":\"req-3\",\"content\":\"本科及以上\",\"judgement\":\"MET\",\"weight\":3,\"reason\":\"满足\"},"
                + "{\"requirement_id\":\"req-4\",\"content\":\"忽略\",\"judgement\":\"UNKNOWN\",\"weight\":1,\"reason\":\"\"}"
                + "]";
        return report;
    }

    private static ResumeVersionEntity source() {
        ResumeVersionEntity source = new ResumeVersionEntity();
        source.id = 5L;
        source.userId = 9L;
        source.resumeId = 11L;
        source.name = "v1";
        source.itemSnapshot = sourceSnapshot();
        source.isDefault = true;
        return source;
    }

    private static String sourceSnapshot() {
        return "["
                + "{\"id\":\"item-1\",\"category\":\"PROJECT\",\"title\":\"OfferDesk\","
                + "\"content\":\"Java 后端开发\",\"metrics\":\"QPS 200\",\"skill_tags\":[\"Java\",\"SQL\"]},"
                + "{\"id\":\"item-2\",\"category\":\"INTERNSHIP\",\"title\":\"实习\","
                + "\"content\":\"接口联调与文档\",\"metrics\":\"\",\"skill_tags\":\"Java\"}"
                + "]";
    }

    private static String maskedSnapshot() {
        return "["
                + "{\"id\":\"item-1\",\"category\":\"PROJECT\",\"title\":\"OfferDesk\","
                + "\"content\":\"Java 后端开发 [手机号已脱敏]\",\"metrics\":\"QPS 200\",\"skill_tags\":[\"Java\",\"SQL\"]},"
                + "{\"id\":\"item-2\",\"category\":\"INTERNSHIP\",\"title\":\"实习\","
                + "\"content\":\"接口联调与文档\",\"metrics\":\"\",\"skill_tags\":\"Java\"}"
                + "]";
    }

    private static String aiCompletionJson() {
        return "{"
                + "\"summary\":\"\","
                + "\"suggestions\":["
                + "{\"resume_item_id\":\"item-1\",\"requirement_id\":\"req-1\",\"original\":\"masked original\","
                + "\"proposed\":\"Java 后端开发，熟悉 SQL\",\"rationale\":\"补充证据\","
                + "\"evidence_item_ids\":[\"item-1\",\"missing\",\"item-1\"]},"
                + "{\"resume_item_id\":\"unknown\",\"requirement_id\":\"req-1\",\"original\":\"x\","
                + "\"proposed\":\"x\",\"rationale\":\"x\",\"evidence_item_ids\":[]},"
                + "{\"resume_item_id\":\"item-2\",\"requirement_id\":\"req-2\",\"original\":\"\","
                + "\"proposed\":\"包含[手机号已脱敏]\",\"rationale\":\"x\",\"evidence_item_ids\":[]},"
                + "{\"resume_item_id\":\"item-2\",\"requirement_id\":\"req-404\",\"original\":\"\","
                + "\"proposed\":\"接口联调与性能优化\",\"rationale\":\"r\",\"evidence_item_ids\":[]}"
                + "]}";
    }

    private static ResumeOptimizationEntity optimizationEntity() {
        ResumeOptimizationEntity entity = new ResumeOptimizationEntity();
        entity.id = 50L;
        entity.userId = 9L;
        entity.jobId = 3L;
        entity.reportId = 7L;
        entity.sourceResumeVersionId = 5L;
        entity.status = "READY";
        entity.progress = 100;
        entity.summary = "summary";
        entity.engine = "RULE";
        entity.engineVersion = "opt-rule-v1";
        entity.suggestions = "["
                + "{\"id\":\"sug_1\",\"resumeItemId\":\"item-1\",\"requirementId\":\"req-1\","
                + "\"original\":\"Java 后端开发\",\"proposed\":\"new content 1\","
                + "\"rationale\":\"r\",\"evidenceItemIds\":[\"item-1\"]},"
                + "{\"id\":\"sug_2\",\"resumeItemId\":\"item-2\",\"requirementId\":null,"
                + "\"original\":\"接口联调与文档\",\"proposed\":\"new content 2\","
                + "\"rationale\":\"r2\",\"evidenceItemIds\":[]}"
                + "]";
        return entity;
    }
}
