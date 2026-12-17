package com.offerdesk.module.user.match.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.offerdesk.common.ai.AiClient;
import com.offerdesk.common.api.BizException;
import com.offerdesk.common.ratelimit.RateLimitService;
import com.offerdesk.common.web.RequestContext;
import com.offerdesk.module.user.account.service.AccountWriteGuard;
import com.offerdesk.module.user.account.service.DesensitizeService;
import com.offerdesk.module.user.ai.service.AiGate;
import com.offerdesk.module.user.ai.service.AiUsageService;
import com.offerdesk.module.user.job.domain.entity.JobEntity;
import com.offerdesk.module.user.job.mapper.JobMapper;
import com.offerdesk.module.user.match.domain.entity.AiAnalysisEntity;
import com.offerdesk.module.user.match.domain.entity.MatchReportEntity;
import com.offerdesk.module.user.match.domain.vo.AiAnalysisVO;
import com.offerdesk.module.user.match.mapper.AiAnalysisMapper;
import com.offerdesk.module.user.match.mapper.MatchReportMapper;
import com.offerdesk.module.user.match.service.impl.AiAnalysisServiceImpl;
import com.offerdesk.module.user.resume.domain.entity.ResumeVersionEntity;
import com.offerdesk.module.user.resume.mapper.ResumeMapper;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class AiAnalysisServiceTest {

    @Mock
    private AiAnalysisMapper analysisMapper;
    @Mock
    private MatchReportMapper reportMapper;
    @Mock
    private JobMapper jobMapper;
    @Mock
    private ResumeMapper resumeMapper;
    @Mock
    private DesensitizeService desensitizeService;
    @Mock
    private AiClient aiClient;
    @Mock
    private AiGate aiGate;
    @Mock
    private AiUsageService aiUsageService;
    @Mock
    private RateLimitService rateLimitService;
    @Mock
    private AccountWriteGuard accountWriteGuard;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private AiAnalysisServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new AiAnalysisServiceImpl(analysisMapper, reportMapper, jobMapper, resumeMapper,
                desensitizeService, aiClient, aiGate, aiUsageService, objectMapper,
                rateLimitService, accountWriteGuard);
        RequestContext.setUserId(9L);
        lenient().when(aiClient.readJson(anyString())).thenAnswer(invocation ->
                objectMapper.readTree((String) invocation.getArgument(0)));
    }

    @AfterEach
    void tearDown() {
        RequestContext.clear();
    }

    @Test
    void getReturnsParsedAnalysisOrNull() {
        when(reportMapper.findById(9L, 7L)).thenReturn(report());
        AiAnalysisEntity entity = new AiAnalysisEntity();
        entity.reportId = 7L;
        entity.model = "deepseek-chat";
        entity.createdAt = LocalDateTime.of(2026, 12, 1, 10, 0);
        entity.content = "{\"summary\":\"匹配良好\",\"strengths\":[\"Java\",\"SQL\"],"
                + "\"risks\":[\"缺少 Go\"],\"actions\":[\"补充项目证据\"]}";
        AiAnalysisEntity broken = new AiAnalysisEntity();
        broken.reportId = 7L;
        broken.content = "not-json";
        when(analysisMapper.find(9L, 7L, "MATCH_REVIEW")).thenReturn(null, entity, broken);

        assertNull(service.get(7L));

        AiAnalysisVO vo = service.get(7L);
        assertEquals("7", vo.reportId());
        assertEquals("匹配良好", vo.summary());
        assertEquals(java.util.List.of("Java", "SQL"), vo.strengths());
        assertEquals(java.util.List.of("缺少 Go"), vo.risks());
        assertEquals(java.util.List.of("补充项目证据"), vo.actions());
        assertEquals("deepseek-chat", vo.model());
        assertNotNull(vo.createdAt());

        AiAnalysisVO empty = service.get(7L);
        assertEquals("", empty.summary());
        assertTrue(empty.strengths().isEmpty());
        assertTrue(empty.risks().isEmpty());
        assertTrue(empty.actions().isEmpty());
    }

    @Test
    void getRejectsMissingReport() {
        when(reportMapper.findById(9L, 99L)).thenReturn(null);

        assertThrows(BizException.class, () -> service.get(99L));
    }

    @Test
    void generateBuildsPromptCallsModelAndPersistsAnalysis() {
        MatchReportEntity report = report();
        JobEntity job = job();
        ResumeVersionEntity version = new ResumeVersionEntity();
        version.id = 5L;
        version.itemSnapshot = "[{\"category\":\"项目\",\"title\":\"OfferDesk\","
                + "\"content\":\"Java backend\",\"metrics\":\"QPS 200\",\"skill_tags\":[\"Java\"]}]";
        when(reportMapper.findById(9L, 7L)).thenReturn(report, report);
        when(jobMapper.findById(9L, 3L)).thenReturn(job);
        when(resumeMapper.findVersion(9L, 5L)).thenReturn(version);
        when(desensitizeService.maskForUser(9L, "raw jd text")).thenReturn("masked jd");
        when(desensitizeService.maskForUser(9L, version.itemSnapshot)).thenReturn(version.itemSnapshot);
        when(aiClient.maxTokens()).thenReturn(1600);
        when(aiClient.model()).thenReturn("deepseek-chat");
        AiClient.AiCompletion completion = new AiClient.AiCompletion(
                "{\"summary\":\"整体匹配\",\"strengths\":[\"Java\",\" \"],"
                        + "\"risks\":[\"Go 缺口\"],\"actions\":[\"补证据\"]}",
                120, 80, 300);
        when(aiClient.completeWithUsage(anyString(), anyString(), eq(4096))).thenReturn(completion);
        AiAnalysisEntity[] stored = new AiAnalysisEntity[1];
        when(analysisMapper.find(9L, 7L, "MATCH_REVIEW")).thenAnswer(invocation -> stored[0]);
        doAnswer(invocation -> {
            AiAnalysisEntity entity = invocation.getArgument(0);
            entity.id = 1L;
            entity.createdAt = LocalDateTime.of(2026, 12, 1, 10, 0);
            stored[0] = entity;
            return 1;
        }).when(analysisMapper).upsert(any(AiAnalysisEntity.class));

        AiAnalysisVO result = service.generate(7L);

        assertEquals("7", result.reportId());
        assertEquals("整体匹配", result.summary());
        assertEquals(java.util.List.of("Java"), result.strengths());
        assertEquals(java.util.List.of("Go 缺口"), result.risks());
        assertEquals("deepseek-chat", result.model());
        verify(rateLimitService).checkUserStrict("ai-analysis", 9L, 5, Duration.ofMinutes(10));
        verify(accountWriteGuard, times(2)).requireWritable(9L);
        verify(aiGate).requireText(9L);
        verify(aiUsageService).record(eq(9L), eq("AI_ANALYSIS"), eq(7L), eq("deepseek-chat"),
                eq(completion), eq(true), isNull());
        ArgumentCaptor<String> prompt = ArgumentCaptor.forClass(String.class);
        verify(aiClient).completeWithUsage(anyString(), prompt.capture(), eq(4096));
        assertTrue(prompt.getValue().contains("masked jd"));
        assertTrue(prompt.getValue().contains("OfferDesk"));
        assertTrue(prompt.getValue().contains("gate_items"));
        ArgumentCaptor<AiAnalysisEntity> saved = ArgumentCaptor.forClass(AiAnalysisEntity.class);
        verify(analysisMapper).upsert(saved.capture());
        assertEquals(9L, saved.getValue().userId);
        assertEquals(7L, saved.getValue().reportId);
        assertEquals("MATCH_REVIEW", saved.getValue().kind);
        assertTrue(saved.getValue().content.contains("\"summary\":\"整体匹配\""));
    }

    @Test
    void generateRejectsEmptyModelOutputAndMissingReport() {
        MatchReportEntity report = report();
        when(reportMapper.findById(9L, 7L)).thenReturn(report, report);
        when(jobMapper.findById(9L, 3L)).thenReturn(null);
        when(resumeMapper.findVersion(9L, 5L)).thenReturn(null);
        when(aiClient.maxTokens()).thenReturn(0);
        when(aiClient.model()).thenReturn("deepseek-chat");
        when(aiClient.completeWithUsage(anyString(), anyString(), eq(4096)))
                .thenReturn(new AiClient.AiCompletion("{}", 10, 5, 100));

        assertThrows(BizException.class, () -> service.generate(7L));
        verify(analysisMapper, never()).upsert(any());

        when(reportMapper.findById(9L, 99L)).thenReturn(null);
        assertThrows(BizException.class, () -> service.generate(99L));
        verify(aiGate, never()).requireText(99L);
    }

    @Test
    void generateStopsWhenReportDisappearsDuringModelCall() {
        MatchReportEntity report = report();
        when(reportMapper.findById(9L, 7L)).thenReturn(report, (MatchReportEntity) null);
        when(jobMapper.findById(9L, 3L)).thenReturn(null);
        when(resumeMapper.findVersion(9L, 5L)).thenReturn(null);
        when(aiClient.maxTokens()).thenReturn(4096);
        when(aiClient.completeWithUsage(anyString(), anyString(), eq(4096)))
                .thenReturn(new AiClient.AiCompletion(
                        "{\"summary\":\"ok\",\"strengths\":[],\"risks\":[],\"actions\":[]}", 10, 5, 100));

        assertThrows(BizException.class, () -> service.generate(7L));
        verify(aiUsageService, never()).record(anyLong(), anyString(), anyLong(), anyString(),
                any(), eq(true), any());
        verify(analysisMapper, never()).upsert(any());
    }

    @Test
    void generateHandlesNullResumeInvalidReportJsonAndPlainValues() {
        MatchReportEntity report = report();
        report.resumeVersionId = null;
        report.inputSnapshot = "not-json";
        report.items = "[\"raw\",{\"content\":\"Java\",\"judgement\":\"MET\"}]";
        report.gaps = "{\"not\":\"array\"}";
        when(reportMapper.findById(9L, 7L)).thenReturn(report, report);
        when(jobMapper.findById(9L, 3L)).thenReturn(null);
        when(aiClient.maxTokens()).thenReturn(2048);
        when(aiClient.model()).thenReturn("deepseek-chat");
        when(aiClient.completeWithUsage(anyString(), anyString(), eq(4096)))
                .thenReturn(new AiClient.AiCompletion(
                        "{\"summary\":\"ok\",\"strengths\":[],\"risks\":[],\"actions\":[]}", 10, 5, 100));
        AiAnalysisEntity[] stored = new AiAnalysisEntity[1];
        when(analysisMapper.find(9L, 7L, "MATCH_REVIEW")).thenAnswer(invocation -> stored[0]);
        doAnswer(invocation -> {
            AiAnalysisEntity entity = invocation.getArgument(0);
            entity.createdAt = LocalDateTime.of(2026, 12, 1, 10, 0);
            stored[0] = entity;
            return 1;
        }).when(analysisMapper).upsert(any(AiAnalysisEntity.class));

        AiAnalysisVO result = service.generate(7L);

        assertEquals("ok", result.summary());
        verify(resumeMapper, never()).findVersion(anyLong(), anyLong());
    }

    private static MatchReportEntity report() {
        MatchReportEntity report = new MatchReportEntity();
        report.id = 7L;
        report.userId = 9L;
        report.jobId = 3L;
        report.resumeVersionId = 5L;
        report.score = 82;
        report.rawScore = 86;
        report.capped = true;
        report.capScore = 82;
        report.capReason = "missing degree";
        report.coverageRatio = new BigDecimal("0.8");
        report.gateScore = new BigDecimal("0.7");
        report.items = "[{\"content\":\"Java\",\"req_type\":\"skill\",\"weight\":3,"
                + "\"judgement\":\"MET\",\"reason\":\"项目经验\"}]";
        report.gaps = "[{\"title\":\"Go\",\"suggestion\":\"补充项目\"}]";
        report.inputSnapshot = "{\"gate_items\":[{\"key\":\"degree\"}],\"profile\":{\"city\":\"广州\"}}";
        return report;
    }

    private static JobEntity job() {
        JobEntity job = new JobEntity();
        job.id = 3L;
        job.title = "Java Backend";
        job.company = "Demo Co";
        job.city = "广州";
        job.salaryRange = "20-30K";
        job.jobFamily = "TECH";
        job.jdRaw = "raw jd text";
        return job;
    }
}
