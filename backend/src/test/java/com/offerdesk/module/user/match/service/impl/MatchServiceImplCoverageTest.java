package com.offerdesk.module.user.match.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.offerdesk.common.api.BizException;
import com.offerdesk.common.settings.service.SystemSettingsService;
import com.offerdesk.common.web.RequestContext;
import com.offerdesk.module.user.account.domain.entity.UserEntity;
import com.offerdesk.module.user.account.domain.entity.UserProfileEntity;
import com.offerdesk.module.user.account.mapper.UserMapper;
import com.offerdesk.module.user.account.mapper.UserProfileMapper;
import com.offerdesk.module.user.job.domain.entity.JobEntity;
import com.offerdesk.module.user.job.domain.entity.RequirementEntity;
import com.offerdesk.module.user.job.mapper.JobMapper;
import com.offerdesk.module.user.job.mapper.RequirementMapper;
import com.offerdesk.module.user.job.support.JobFamilySupport;
import com.offerdesk.module.user.match.config.MatchRuleProperties;
import com.offerdesk.module.user.match.domain.dto.MatchItemJudgementRequest;
import com.offerdesk.module.user.match.domain.dto.MatchRequest;
import com.offerdesk.module.user.match.domain.entity.MatchReportEntity;
import com.offerdesk.module.user.match.domain.vo.MatchReportListResponse;
import com.offerdesk.module.user.match.domain.vo.MatchReportVO;
import com.offerdesk.module.user.match.mapper.MatchReportMapper;
import com.offerdesk.module.user.match.support.CapabilityMatchEngine;
import com.offerdesk.module.user.match.support.CapabilityMatchEngine.RequirementMatch;
import com.offerdesk.module.user.resume.domain.entity.ResumeVersionEntity;
import com.offerdesk.module.user.resume.mapper.ResumeMapper;
import com.offerdesk.module.user.resume.service.ResumeService;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class MatchServiceImplCoverageTest {

    private static final long USER_ID = 58L;
    private static final long JOB_ID = 79L;

    @Mock
    private JobMapper jobMapper;
    @Mock
    private RequirementMapper requirementMapper;
    @Mock
    private ResumeMapper resumeMapper;
    @Mock
    private ResumeService resumeService;
    @Mock
    private MatchReportMapper matchReportMapper;
    @Mock
    private UserMapper userMapper;
    @Mock
    private UserProfileMapper profileMapper;
    @Mock
    private JobFamilySupport familySupport;
    @Mock
    private SystemSettingsService systemSettingsService;
    @Mock
    private CapabilityMatchEngine capabilityMatchEngine;

    private MatchServiceImpl service;
    private final AtomicReference<MatchReportEntity> savedReport = new AtomicReference<>();

    @BeforeEach
    void setUp() {
        ObjectMapper objectMapper = new ObjectMapper()
                .setPropertyNamingStrategy(PropertyNamingStrategies.SNAKE_CASE)
                .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
        service = new MatchServiceImpl(jobMapper, requirementMapper, resumeMapper, resumeService,
                matchReportMapper, userMapper, profileMapper, familySupport, systemSettingsService,
                capabilityMatchEngine, new MatchRuleProperties(), objectMapper);
        RequestContext.setUserId(USER_ID);
        savedReport.set(null);
    }

    @AfterEach
    void tearDown() {
        RequestContext.clear();
    }

    @Test
    void generateRejectsMissingJobUnsupportedEngineAndMissingRequirements() {
        when(jobMapper.findById(USER_ID, JOB_ID)).thenReturn(null);
        assertThrows(BizException.class, () -> service.generate(JOB_ID, null));

        JobEntity job = job("后端开发工程师", null, null, null);
        when(jobMapper.findById(USER_ID, JOB_ID)).thenReturn(job);
        assertThrows(BizException.class, () -> service.generate(JOB_ID, new MatchRequest(null, " llm ")));
        verify(requirementMapper, never()).listByJob(anyLong(), anyLong());

        when(requirementMapper.listByJob(USER_ID, JOB_ID)).thenReturn(List.of());
        assertThrows(BizException.class, () -> service.generate(JOB_ID, new MatchRequest(null, null)));
    }

    @Test
    void generateRejectsInvalidResumeVersionAndMissingUser() {
        JobEntity job = job("后端开发工程师", null, null, null);
        List<RequirementEntity> requirements = List.of(requirement(1L, "Java", "SKILL", 3));
        when(jobMapper.findById(USER_ID, JOB_ID)).thenReturn(job);
        when(requirementMapper.listByJob(USER_ID, JOB_ID)).thenReturn(requirements);

        assertThrows(BizException.class, () -> service.generate(JOB_ID,
                new MatchRequest("not-a-number", "RULE")));

        when(resumeMapper.findActiveVersion(USER_ID, 20L)).thenReturn(null);
        assertThrows(BizException.class, () -> service.generate(JOB_ID,
                new MatchRequest("20", "RULE")));

        ResumeVersionEntity version = version("[]");
        when(resumeMapper.findActiveVersion(USER_ID, 20L)).thenReturn(version);
        when(userMapper.findById(USER_ID)).thenReturn(null);
        assertThrows(BizException.class, () -> service.generate(JOB_ID,
                new MatchRequest("20", "RULE")));
    }

    @Test
    void generateWrapsInvalidSnapshotJson() {
        JobEntity job = job("后端开发工程师", null, null, null);
        ResumeVersionEntity version = version("not-json");
        when(jobMapper.findById(USER_ID, JOB_ID)).thenReturn(job);
        when(requirementMapper.listByJob(USER_ID, JOB_ID))
                .thenReturn(List.of(requirement(1L, "Java", "SKILL", 3)));
        when(resumeMapper.findActiveVersion(USER_ID, 20L)).thenReturn(version);

        assertThrows(BizException.class, () -> service.generate(JOB_ID,
                new MatchRequest("20", "RULE")));
    }

    @Test
    void generateWithExplicitVersionAutoEngineAndManualReviewPending() {
        JobEntity job = job("后端开发工程师", "上海", null, null);
        UserEntity user = user("上海");
        ResumeVersionEntity version = version(" ");
        List<RequirementEntity> requirements = List.of(requirement(1L, "Java", "SKILL", 3));
        stubInsertAndFind();

        when(jobMapper.findById(USER_ID, JOB_ID)).thenReturn(job);
        when(requirementMapper.listByJob(USER_ID, JOB_ID)).thenReturn(requirements);
        when(resumeMapper.findActiveVersion(USER_ID, 20L)).thenReturn(version);
        when(userMapper.findById(USER_ID)).thenReturn(user);
        when(profileMapper.findByUser(USER_ID)).thenReturn(null);
        when(systemSettingsService.manualReviewEnabled()).thenReturn(true);
        when(capabilityMatchEngine.match(anyList(), anyList()))
                .thenReturn(List.of(match(1.0, "e1", "Java项目")));

        MatchReportVO report = service.generate(JOB_ID, new MatchRequest(" 20 ", " auto "));

        assertEquals(100, report.score());
        assertEquals("RULE", report.engine());
        assertTrue(report.gate().items().stream()
                .anyMatch(item -> "城市".equals(item.type()) && "MET".equals(item.judgement())));
        assertEquals("PENDING", savedReport.get().reviewStatus);
        verify(resumeService, never()).ensureMatchVersion(USER_ID);

        when(systemSettingsService.manualReviewEnabled()).thenReturn(false);
        when(jobMapper.findById(USER_ID, JOB_ID)).thenReturn(job);
        when(requirementMapper.listByJob(USER_ID, JOB_ID)).thenReturn(requirements);
        when(resumeMapper.findActiveVersion(USER_ID, 20L)).thenReturn(version);
        when(userMapper.findById(USER_ID)).thenReturn(user);
        when(profileMapper.findByUser(USER_ID)).thenReturn(null);
        when(capabilityMatchEngine.match(anyList(), anyList()))
                .thenReturn(List.of(match(1.0, "e1", "Java项目")));
        MatchReportVO reviewed = service.generate(JOB_ID, new MatchRequest("20", null));
        assertEquals(100, reviewed.score());
    }

    @Test
    void generateProfilePreferenceGatesAllMet() {
        JobEntity job = job("高级后端工程师", "上海", "20-30K", "TECH");
        UserProfileEntity profile = profile("BACHELOR", null, "[\"上海\"]", "25-35K",
                "[\"技术\"]", "SENIOR");
        when(familySupport.matches("TECH", List.of("技术"))).thenReturn(true);
        when(familySupport.textOf("TECH")).thenReturn("技术");

        MatchReportVO report = runGenerate(job, List.of(requirement(1L, "Java", "SKILL", 3)),
                user(null), profile, "[]", List.of(match(1.0, "e1", "Java项目")), false);

        assertEquals(100, report.score());
        assertTrue(report.gate().items().stream()
                .anyMatch(item -> "城市".equals(item.type()) && "MET".equals(item.judgement())));
        assertTrue(report.gate().items().stream()
                .anyMatch(item -> "薪资".equals(item.type()) && "MET".equals(item.judgement())));
        assertTrue(report.gate().items().stream()
                .anyMatch(item -> "岗位族".equals(item.type()) && "MET".equals(item.judgement())));
        assertTrue(report.gate().items().stream()
                .anyMatch(item -> "职级".equals(item.type()) && "MET".equals(item.judgement())));
        assertEquals("REVIEWED", savedReport.get().reviewStatus);
    }

    @Test
    void generateProfilePreferenceFailuresAndHardCap() {
        JobEntity job = job("初级后端", "北京", "10-15K", "OTHER");
        UserProfileEntity profile = profile("BACHELOR", null, "[\"上海\"]", "25-30K",
                "[\"产品\"]", "LEAD");

        MatchReportVO report = runGenerate(job, List.of(requirement(1L, "Java", "SKILL", 3)),
                user(null), profile, "[]", List.of(match(1.0, "e1", "Java项目")), false);

        assertEquals(71, report.rawScore());
        assertEquals(60, report.score());
        assertTrue(report.capped());
        assertEquals(60, report.capScore());
        assertEquals("GATE_FAIL", report.capReason());
        assertTrue(report.gate().items().stream()
                .anyMatch(item -> "城市".equals(item.type()) && "FAIL".equals(item.judgement())));
        assertTrue(report.gate().items().stream()
                .anyMatch(item -> "薪资".equals(item.type()) && "FAIL".equals(item.judgement())));
        assertTrue(report.gate().items().stream()
                .anyMatch(item -> "岗位族".equals(item.type()) && "NEAR".equals(item.judgement())));
        assertTrue(report.gate().items().stream()
                .anyMatch(item -> "职级".equals(item.type()) && "FAIL".equals(item.judgement())));
    }

    @Test
    void generateSalaryExpectedAboveRangeNearTolerance() {
        JobEntity job = job("后端开发工程师", null, "10-15K", null);
        UserProfileEntity profile = profile(null, null, "[]", "17-20K", "[]", null);

        MatchReportVO report = runGenerate(job, List.of(requirement(1L, "Java", "SKILL", 3)),
                user(null), profile, "[]", List.of(match(1.0, "e1", "Java项目")), false);

        assertEquals(96, report.score());
        assertFalse(report.capped());
        assertTrue(report.gate().items().stream()
                .anyMatch(item -> "薪资".equals(item.type()) && "NEAR".equals(item.judgement())));
    }

    @Test
    void generateSalaryLowerBoundAboveExpectedFails() {
        JobEntity job = job("后端开发工程师", null, "10-15K", null);
        UserProfileEntity profile = profile(null, null, "[]", "5-6K", "[]", null);

        MatchReportVO report = runGenerate(job, List.of(requirement(1L, "Java", "SKILL", 3)),
                user(null), profile, "[]", List.of(match(1.0, "e1", "Java项目")), false);

        assertTrue(report.gate().items().stream()
                .anyMatch(item -> "薪资".equals(item.type()) && "FAIL".equals(item.judgement())));
        assertEquals(93, report.score());
        assertFalse(report.capped());
    }

    @Test
    void generateEducationGateUsesEvidenceForMetAndNear() {
        JobEntity job = job("后端开发工程师", null, null, null);
        UserProfileEntity profile = profile(null, null, "[]", null, "[]", null);
        String metSnapshot = "[{\"id\":\"e1\",\"title\":\"学历\",\"content\":\"本科 计算机\","
                + "\"metrics\":\"GPA 3.8\",\"skill_tags\":[\"Java\"],\"raw_tags\":[\"本科\"]}]";

        MatchReportVO met = runGenerate(job,
                List.of(requirement(1L, "本科及以上", "EDUCATION", 3)), user(null), profile,
                metSnapshot, List.of(match(1.0, "e1", "学历")), false);

        assertTrue(met.gate().items().stream()
                .anyMatch(item -> "学历".equals(item.type()) && "MET".equals(item.judgement())));
        MatchReportVO.MatchItem metItem = met.items().get(0);
        assertEquals("MET", metItem.judgement());
        assertEquals("e1", metItem.evidenceItemId());
        assertEquals("学历", metItem.evidenceTitle());
        assertTrue(metItem.reason().contains("能力库证据满足"));

        String nearSnapshot = "[{\"id\":\"e2\",\"title\":\"学历\",\"content\":\"大专\"}]";
        MatchReportVO near = runGenerate(job,
                List.of(requirement(1L, "本科及以上", "EDUCATION", 3)), user(null), profile,
                nearSnapshot, List.of(match(1.0, "e2", "学历")), false);

        assertEquals(50, near.rawScore());
        assertEquals(50, near.score());
        assertFalse(near.capped());
        assertEquals(75, near.capScore());
        assertEquals("GATE_NEAR", near.capReason());
        assertTrue(near.gate().items().stream()
                .anyMatch(item -> "学历".equals(item.type()) && "NEAR".equals(item.judgement())));
        assertEquals("PARTIAL", near.items().get(0).judgement());
    }

    @Test
    void generateEducationGateEvidenceFailsAndMissingEvidenceIsNear() {
        JobEntity job = job("后端开发工程师", null, null, null);
        UserProfileEntity profile = profile(null, null, "[]", null, "[]", null);
        String failSnapshot = "[{\"id\":\"e3\",\"title\":\"学历\",\"content\":\"大专\"}]";

        MatchReportVO fail = runGenerate(job,
                List.of(requirement(1L, "硕士及以上", "EDUCATION", 3)), user(null), profile,
                failSnapshot, List.of(match(1.0, "e3", "学历")), false);

        assertEquals(0, fail.rawScore());
        assertEquals(0, fail.score());
        assertFalse(fail.capped());
        assertEquals(60, fail.capScore());
        assertEquals("GATE_FAIL", fail.capReason());
        assertTrue(fail.gate().items().stream()
                .anyMatch(item -> "学历".equals(item.type()) && "FAIL".equals(item.judgement())));
        assertEquals("MISSING", fail.items().get(0).judgement());
        assertEquals("e3", fail.items().get(0).evidenceItemId());

        MatchReportVO missing = runGenerate(job,
                List.of(requirement(1L, "本科及以上", "EDUCATION", 3)), user(null), profile,
                "[]", List.of(match(1.0, "e1", "Java")), false);
        assertTrue(missing.gate().items().stream()
                .anyMatch(item -> "学历".equals(item.type()) && "NEAR".equals(item.judgement())
                        && item.note().contains("能力库未填写学历")));
    }

    @Test
    void generateExperienceGateProfileNearAndFar() {
        JobEntity job = job("后端开发工程师", null, null, null);
        UserProfileEntity nearProfile = profile("BACHELOR", "2", "[]", null, "[]", null);

        MatchReportVO near = runGenerate(job,
                List.of(requirement(1L, "3-5年经验", "EXPERIENCE", 3)), user(null), nearProfile,
                "[]", List.of(match(1.0, "e1", "Java")), false);
        assertTrue(near.gate().items().stream()
                .anyMatch(item -> "经验".equals(item.type()) && "NEAR".equals(item.judgement())
                        && item.note().contains("接近门槛")));

        UserProfileEntity farProfile = profile("BACHELOR", "0", "[]", null, "[]", null);
        MatchReportVO far = runGenerate(job,
                List.of(requirement(1L, "3-5年经验", "EXPERIENCE", 3)), user(null), farProfile,
                "[]", List.of(match(1.0, "e1", "Java")), false);
        assertTrue(far.gate().items().stream()
                .anyMatch(item -> "经验".equals(item.type()) && "FAIL".equals(item.judgement())
                        && item.note().contains("差距较大")));
    }

    @Test
    void generateExperienceGateUsesEvidenceWhenProfileYearsMissing() {
        JobEntity job = job("后端开发工程师", null, null, null);
        String snapshot = "[{\"id\":\"e1\",\"title\":\"工作经历\",\"content\":\"5年 Java 开发经验\"}]";
        MatchReportVO met = runGenerate(job,
                List.of(requirement(1L, "3-5年经验", "EXPERIENCE", 3)), user(null), null,
                snapshot, List.of(match(1.0, "e1", "工作经历")), false);

        assertTrue(met.gate().items().stream()
                .anyMatch(item -> "经验".equals(item.type()) && "MET".equals(item.judgement())
                        && item.note().contains("能力库证据显示")));
        assertEquals("e1", met.items().get(0).evidenceItemId());
        assertEquals("工作经历", met.items().get(0).evidenceTitle());

        String nearSnapshot = "[{\"id\":\"e2\",\"title\":\"工作经历\",\"content\":\"2年经验\"}]";
        MatchReportVO near = runGenerate(job,
                List.of(requirement(1L, "3-5年经验", "EXPERIENCE", 3)), user(null), null,
                nearSnapshot, List.of(match(1.0, "e2", "工作经历")), false);
        assertTrue(near.gate().items().stream()
                .anyMatch(item -> "经验".equals(item.type()) && "NEAR".equals(item.judgement())
                        && item.note().contains("接近门槛")));
    }

    @Test
    void generateLanguageGateMetAndNear() {
        JobEntity job = job("后端开发工程师", null, null, null);
        String metSnapshot = "[{\"id\":\"e1\",\"title\":\"语言能力\",\"content\":\"英语 六级 可沟通\"}]";

        MatchReportVO met = runGenerate(job,
                List.of(requirement(1L, "英语流利", "SKILL", 3)), user(null), null, metSnapshot,
                List.of(match(1.0, "e1", "语言能力")), false);
        assertTrue(met.gate().items().stream()
                .anyMatch(item -> "语言".equals(item.type()) && "MET".equals(item.judgement())));
        assertEquals("e1", met.items().get(0).evidenceItemId());
        assertEquals("语言能力", met.items().get(0).evidenceTitle());

        MatchReportVO near = runGenerate(job,
                List.of(requirement(1L, "英语流利", "SKILL", 3)), user(null), null, "[]",
                List.of(match(1.0, "e1", "语言能力")), false);
        assertTrue(near.gate().items().stream()
                .anyMatch(item -> "语言".equals(item.type()) && "NEAR".equals(item.judgement())
                        && item.note().contains("未找到语言证据")));
    }

    @Test
    void generateCapabilityJudgementReasonsAndGaps() {
        JobEntity job = job("后端开发工程师", null, null, null);
        List<RequirementEntity> requirements = List.of(
                requirement(1L, "Java 或 Python", "SKILL", 3),
                requirement(2L, "Spring", "SKILL", 3),
                requirement(3L, "MySQL", "SKILL", 2),
                requirement(4L, "Go 或 Rust", "SKILL", 2),
                requirement(5L, "Redis", " ", null),
                requirement(6L, "沟通能力", "SKILL", 3),
                requirement(null, null, " ", null));
        List<RequirementMatch> matches = Arrays.asList(
                new RequirementMatch(true, true, List.of("JAVA", "PY"), List.of("Java", "Python"),
                        List.of("JAVA"), List.of("Java"), List.of("Python"), 0.8, "e1", "Java项目"),
                new RequirementMatch(true, false, List.of("SPRING"), List.of("Spring"),
                        List.of("SPRING"), List.of("Spring"), List.of(), 0.9, "e2", " "),
                new RequirementMatch(true, false, List.of("MYSQL"), List.of("MySQL"),
                        List.of("SQL"), List.of("SQL"), List.of("MySQL"), 0.4, "e3", null),
                new RequirementMatch(true, true, List.of("GO", "RUST"), List.of("Go", "Rust"),
                        List.of(), List.of(), List.of("Go", "Rust"), 0.0, null, null),
                new RequirementMatch(true, false, List.of("REDIS"), List.of("Redis"),
                        List.of(), List.of(), List.of("Redis"), 0.0, null, null),
                new RequirementMatch(false, false, List.of(), List.of(), List.of(), List.of(),
                        List.of(), 0.0, null, null));

        MatchReportVO report = runGenerate(job, requirements, user(null), null, "[]", matches, false);

        assertEquals(7, report.items().size());
        MatchReportVO.MatchItem first = report.items().get(0);
        assertEquals("MET", first.judgement());
        assertEquals("满足任一能力：Java，引用能力「Java项目」", first.reason());
        MatchReportVO.MatchItem second = report.items().get(1);
        assertEquals("MET", second.judgement());
        assertEquals("命中能力：Spring", second.reason());
        MatchReportVO.MatchItem third = report.items().get(2);
        assertEquals("PARTIAL", third.judgement());
        assertEquals("命中能力：SQL，还缺：MySQL", third.reason());
        MatchReportVO.MatchItem fourth = report.items().get(3);
        assertEquals("MISSING", fourth.judgement());
        assertEquals("能力库中没有找到任一匹配能力：Go、Rust", fourth.reason());
        MatchReportVO.MatchItem fifth = report.items().get(4);
        assertEquals("MISSING", fifth.judgement());
        assertFalse(fifth.soft());
        assertEquals(1, fifth.weight());
        assertEquals("OTHER", fifth.reqType());
        assertEquals("能力库中没有找到「Redis」的证据", fifth.reason());
        MatchReportVO.MatchItem sixth = report.items().get(5);
        assertEquals("UNKNOWN", sixth.judgement());
        assertTrue(sixth.soft());
        assertEquals("未能把这条要求映射到能力字典，需要人工确认", sixth.reason());
        MatchReportVO.MatchItem seventh = report.items().get(6);
        assertEquals("UNKNOWN", seventh.judgement());
        assertFalse(seventh.soft());
        assertEquals("OTHER", seventh.reqType());
        assertNull(seventh.requirementId());
        assertEquals(5, report.gaps().size());
        assertTrue(report.gaps().stream().anyMatch(gap -> gap.suggestion().contains("部分")));
        assertTrue(report.gaps().stream().anyMatch(gap -> gap.suggestion().contains("直接证明")));
        assertTrue(report.gaps().stream().anyMatch(gap -> gap.suggestion().contains("人工确认")));
    }

    @Test
    void generateBehaviorPreferenceRequiresThresholdAndSupportsHistoryFallback() {
        JobEntity job = job("后端开发工程师", null, null, "TECH");
        UserProfileEntity profile = profile(null, null, "not-json", null, "not-json", null);
        when(profileMapper.topAppliedFamilies(USER_ID))
                .thenReturn(List.of(Map.of("family", "TECH", "count", "12")));

        MatchReportVO below = runGenerate(job, List.of(requirement(1L, "Java", "SKILL", 3)),
                user(null), profile, "{}", List.of(match(1.0, "e1", "Java")), false);
        assertFalse(below.gate().items().stream().anyMatch(item -> "岗位族".equals(item.type())));

        when(profileMapper.topAppliedFamilies(USER_ID))
                .thenReturn(List.of(Map.of("family", "TECH", "count", 12)));
        when(familySupport.textOf("TECH")).thenReturn("技术");
        when(familySupport.matches("TECH", List.of("技术"))).thenReturn(true);
        MatchReportVO history = runGenerate(job, List.of(requirement(1L, "Java", "SKILL", 3)),
                user(null), profile, "[]", List.of(match(1.0, "e1", "Java")), false);

        assertTrue(history.gate().items().stream()
                .anyMatch(item -> "岗位族".equals(item.type()) && "MET".equals(item.judgement())
                        && item.note().contains("投递行为")));
    }

    @Test
    void generateCityGateFallsBackToUserCity() {
        JobEntity job = job("后端开发工程师", "上海", null, null);
        UserProfileEntity profile = profile(null, null, "[]", null, "[]", null);

        MatchReportVO met = runGenerate(job, List.of(requirement(1L, "Java", "SKILL", 3)),
                user("上海"), profile, "[]", List.of(match(1.0, "e1", "Java")), false);
        assertTrue(met.gate().items().stream()
                .anyMatch(item -> "城市".equals(item.type()) && "MET".equals(item.judgement())));

        MatchReportVO fail = runGenerate(job, List.of(requirement(1L, "Java", "SKILL", 3)),
                user("北京"), profile, "[]", List.of(match(1.0, "e1", "Java")), false);
        assertTrue(fail.gate().items().stream()
                .anyMatch(item -> "城市".equals(item.type()) && "FAIL".equals(item.judgement())));
    }

    @Test
    void generateSeniorityNearWhenOneLevelApart() {
        JobEntity job = job("资深后端", null, null, null);
        UserProfileEntity profile = profile(null, null, "[]", null, "[]", "MID");

        MatchReportVO report = runGenerate(job, List.of(requirement(1L, "Java", "SKILL", 3)),
                user(null), profile, "[]", List.of(match(1.0, "e1", "Java")), false);

        assertEquals(96, report.score());
        assertTrue(report.gate().items().stream()
                .anyMatch(item -> "职级".equals(item.type()) && "NEAR".equals(item.judgement())));
    }

    @Test
    void generateWithoutProfileSkipsPreferenceGates() {
        JobEntity job = job("后端开发工程师", "上海", "20-30K", "TECH");
        MatchReportVO report = runGenerate(job, List.of(requirement(1L, "Java", "SKILL", 3)),
                user("上海"), null, "[]", List.of(match(1.0, "e1", "Java")), false);

        assertEquals(100, report.score());
        assertTrue(report.gate().items().stream()
                .anyMatch(item -> "城市".equals(item.type()) && "MET".equals(item.judgement())));
        assertFalse(report.gate().items().stream().anyMatch(item -> "薪资".equals(item.type())));
        assertNotNull(report.inputSnapshot().profile());
    }

    @Test
    void getReturnsMinimalAndFullReportWithJsonFallbacks() {
        when(matchReportMapper.findById(USER_ID, 1L)).thenReturn(null);
        assertThrows(BizException.class, () -> service.get(1L));

        MatchReportEntity minimal = new MatchReportEntity();
        minimal.id = 1L;
        minimal.jobId = JOB_ID;
        minimal.score = null;
        minimal.rawScore = null;
        minimal.items = "not-json";
        minimal.gaps = null;
        minimal.inputSnapshot = null;
        minimal.engine = "RULE";
        minimal.createdAt = null;
        when(matchReportMapper.findById(USER_ID, 1L)).thenReturn(minimal);

        MatchReportVO min = service.get(1L);
        assertEquals("1", min.id());
        assertEquals(0, min.score());
        assertEquals(0, min.rawScore());
        assertFalse(min.capped());
        assertNull(min.createdAt());
        assertTrue(min.items().isEmpty());
        assertTrue(min.gaps().isEmpty());
        assertEquals(1, min.inputSnapshot().jobVersion());
        assertNull(min.inputSnapshot().resumeVersion());
        assertTrue(min.inputSnapshot().resumeItemIds().isEmpty());
        assertEquals("match-capability-v2", min.inputSnapshot().gateRulesVersion());
        assertNull(min.inputSnapshot().profile());
        assertTrue(min.gate().items().isEmpty());

        MatchReportEntity full = new MatchReportEntity();
        full.id = 2L;
        full.jobId = JOB_ID;
        full.resumeVersionId = 20L;
        full.resumeId = 3L;
        full.resumeName = "主简历";
        full.resumeVersionName = "v1";
        full.resumeDeletedAt = LocalDateTime.of(2026, 12, 1, 0, 0);
        full.score = 88;
        full.rawScore = 95;
        full.capped = true;
        full.capScore = 60;
        full.capReason = "GATE_FAIL";
        full.coverageWeighted = new BigDecimal("7.000");
        full.coverageTotal = new BigDecimal("10.000");
        full.coverageRatio = new BigDecimal("0.7000");
        full.gateScore = new BigDecimal("0.5000");
        full.engine = "RULE";
        full.engineVersion = "v2";
        full.createdAt = LocalDateTime.of(2026, 12, 10, 2, 0);
        full.items = "[{\"requirement_id\":\"1\",\"content\":\"Java\",\"req_type\":\"SKILL\","
                + "\"soft\":false,\"manual\":true,\"weight\":3,\"judgement\":\"MET\","
                + "\"evidence_item_id\":\"e1\",\"evidence_title\":\"项目\",\"reason\":\"ok\"}]";
        full.gaps = "[{\"requirement_id\":\"2\",\"title\":\"MySQL\",\"suggestion\":\"补充证据\"}]";
        full.inputSnapshot = "{\"job_version\":2,\"resume_version\":\"20\","
                + "\"resume_item_ids\":[\"e1\",\"e2\"],\"gate_rules_version\":\"vX\","
                + "\"profile\":{\"years_experience\":3,\"highest_degree\":\"BACHELOR\"},"
                + "\"gate_items\":[{\"type\":\"学历\",\"judgement\":\"MET\",\"note\":\"ok\"},"
                + "{\"type\":\"城市\",\"judgement\":\"NEAR\",\"note\":\"n\"}]}";
        when(matchReportMapper.findById(USER_ID, 2L)).thenReturn(full);

        MatchReportVO report = service.get(2L);
        assertEquals("2", report.id());
        assertEquals("20", report.resumeVersionId());
        assertEquals("3", report.resumeId());
        assertEquals("主简历", report.resumeName());
        assertEquals("v1", report.resumeVersionName());
        assertTrue(report.resumeDeleted());
        assertEquals(88, report.score());
        assertEquals(95, report.rawScore());
        assertTrue(report.capped());
        assertEquals(60, report.capScore());
        assertEquals("GATE_FAIL", report.capReason());
        assertEquals(1, report.items().size());
        assertEquals("1", report.items().get(0).requirementId());
        assertEquals("MET", report.items().get(0).judgement());
        assertTrue(report.items().get(0).manual());
        assertEquals(1, report.gaps().size());
        assertEquals("补充证据", report.gaps().get(0).suggestion());
        assertEquals(2, report.gate().items().size());
        assertEquals("学历", report.gate().items().get(0).type());
        assertEquals("NEAR", report.gate().items().get(1).judgement());
        assertEquals(2, report.inputSnapshot().jobVersion());
        assertEquals("20", report.inputSnapshot().resumeVersion());
        assertEquals(List.of("e1", "e2"), report.inputSnapshot().resumeItemIds());
        assertEquals("vX", report.inputSnapshot().gateRulesVersion());
        assertNotNull(report.inputSnapshot().profile());
        assertEquals("BACHELOR", report.inputSnapshot().profile().get("highest_degree"));
        assertEquals("2026-12-10T10:00+08:00", report.createdAt().toString());
    }

    @Test
    void listByJobRejectsMissingJobAndReturnsHistory() {
        when(jobMapper.findById(USER_ID, JOB_ID)).thenReturn(null);
        assertThrows(BizException.class, () -> service.listByJob(JOB_ID));

        JobEntity job = job("后端开发工程师", null, null, null);
        MatchReportEntity report = new MatchReportEntity();
        report.id = 1L;
        report.jobId = JOB_ID;
        report.score = 50;
        report.rawScore = 50;
        report.items = "[]";
        report.gaps = "[]";
        report.inputSnapshot = "{}";
        report.engine = "RULE";
        report.createdAt = LocalDateTime.of(2026, 12, 10, 2, 0);
        when(jobMapper.findById(USER_ID, JOB_ID)).thenReturn(job);
        when(matchReportMapper.listByJob(USER_ID, JOB_ID, 20)).thenReturn(List.of(report));

        MatchReportListResponse response = service.listByJob(JOB_ID);

        assertEquals(1, response.items().size());
        assertEquals("1", response.items().get(0).id());
        assertEquals(50, response.items().get(0).score());
        verify(matchReportMapper).listByJob(USER_ID, JOB_ID, 20);
    }

    @Test
    void updateJudgementRejectsInvalidInputsMissingReportAndMalformedItems() {
        assertThrows(BizException.class, () -> service.updateJudgement(1L, "1", null));
        assertThrows(BizException.class, () -> service.updateJudgement(1L, "1",
                new MatchItemJudgementRequest("bad")));
        verify(matchReportMapper, never()).findById(anyLong(), anyLong());

        when(matchReportMapper.findById(USER_ID, 1L)).thenReturn(null);
        assertThrows(BizException.class, () -> service.updateJudgement(1L, "1",
                new MatchItemJudgementRequest("MET")));

        MatchReportEntity report = new MatchReportEntity();
        report.id = 1L;
        report.jobId = JOB_ID;
        report.version = 1;
        report.items = "not-json";
        when(matchReportMapper.findById(USER_ID, 1L)).thenReturn(report);
        assertThrows(BizException.class, () -> service.updateJudgement(1L, "1",
                new MatchItemJudgementRequest("MET")));

        report.items = "{}";
        assertThrows(BizException.class, () -> service.updateJudgement(1L, "1",
                new MatchItemJudgementRequest("MET")));

        report.items = "[{\"requirement_id\":\"2\",\"content\":\"Java\",\"req_type\":\"SKILL\",\"weight\":3}]";
        assertThrows(BizException.class, () -> service.updateJudgement(1L, "1",
                new MatchItemJudgementRequest("MET")));
        verify(matchReportMapper, never()).updateManualJudgement(any());
    }

    @Test
    void updateJudgementVersionConflictWhenManualUpdateReturnsZero() {
        MatchReportEntity report = new MatchReportEntity();
        report.id = 1L;
        report.jobId = JOB_ID;
        report.version = 1;
        report.gateScore = new BigDecimal("0.8000");
        report.capScore = 75;
        report.capReason = "GATE_NEAR";
        report.items = "[{\"requirement_id\":\"1\",\"content\":\"Java\",\"req_type\":\"SKILL\",\"weight\":3,"
                + "\"judgement\":\"MET\"}]";
        report.inputSnapshot = null;
        when(matchReportMapper.findById(USER_ID, 1L)).thenReturn(report);
        when(jobMapper.findById(USER_ID, JOB_ID)).thenReturn(null);
        when(matchReportMapper.updateManualJudgement(report)).thenReturn(0);

        assertThrows(BizException.class, () -> service.updateJudgement(1L, "1",
                new MatchItemJudgementRequest("MET")));
        verify(matchReportMapper, times(1)).findById(USER_ID, 1L);
    }

    @Test
    void updateJudgementReevaluatesHardGatesForManualJudgementMappings() {
        MatchReportEntity report = new MatchReportEntity();
        report.id = 1L;
        report.jobId = JOB_ID;
        report.resumeVersionId = 20L;
        report.version = 1;
        report.gateScore = new BigDecimal("0.5000");
        report.capScore = 75;
        report.capReason = "GATE_NEAR";
        report.items = "[{\"requirement_id\":\"1\",\"content\":\"本科及以上\",\"req_type\":\"EDUCATION\","
                + "\"weight\":3,\"judgement\":\"MISSING\",\"manual\":false,\"reason\":\"old\"}]";
        report.inputSnapshot = "{\"profile\":{\"years_experience\":2,\"highest_degree\":\"ASSOCIATE\","
                + "\"target_cities\":[\"上海\"],\"expected_salary\":null,\"target_families\":[],"
                + "\"seniority\":null}}";
        report.createdAt = LocalDateTime.of(2026, 12, 10, 2, 0);

        JobEntity job = job("后端开发工程师", null, null, null);
        job.version = 2;
        ResumeVersionEntity version = version("[]");
        when(matchReportMapper.findById(USER_ID, 1L)).thenReturn(report);
        when(jobMapper.findById(USER_ID, JOB_ID)).thenReturn(job);
        when(userMapper.findById(USER_ID)).thenReturn(user("上海"));
        when(resumeMapper.findVersionIncludingArchived(USER_ID, 20L)).thenReturn(version);
        when(matchReportMapper.updateManualJudgement(report)).thenReturn(1);

        MatchReportVO partial = service.updateJudgement(1L, "1",
                new MatchItemJudgementRequest(" partial "));

        assertEquals(50, partial.rawScore());
        assertEquals(50, partial.score());
        assertFalse(partial.capped());
        assertEquals(75, partial.capScore());
        assertEquals("GATE_NEAR", partial.capReason());
        assertEquals("PARTIAL", partial.items().get(0).judgement());
        assertTrue(partial.items().get(0).manual());
        assertEquals("由用户手动确认部分具备该要求", partial.items().get(0).reason());
        assertNotNull(partial.gate().items().stream()
                .filter(item -> "学历".equals(item.type())).findFirst().orElse(null));
        assertTrue(partial.gate().items().stream()
                .anyMatch(item -> "学历".equals(item.type()) && "NEAR".equals(item.judgement())
                        && item.note().equals("人工修正：由用户手动确认部分具备该要求")));

        MatchReportVO missing = service.updateJudgement(1L, "1",
                new MatchItemJudgementRequest("MISSING"));
        assertEquals(0, missing.score());
        assertEquals(60, missing.capScore());
        assertEquals("GATE_FAIL", missing.capReason());
        assertEquals("MISSING", missing.items().get(0).judgement());
        assertTrue(missing.gate().items().stream()
                .anyMatch(item -> "学历".equals(item.type()) && "FAIL".equals(item.judgement())
                        && item.note().equals("人工修正：由用户手动确认暂不具备该要求")));

        MatchReportVO unknown = service.updateJudgement(1L, "1",
                new MatchItemJudgementRequest("UNKNOWN"));
        assertEquals(15, unknown.score());
        assertEquals(75, unknown.capScore());
        assertEquals("GATE_NEAR", unknown.capReason());
        assertEquals("UNKNOWN", unknown.items().get(0).judgement());
        assertTrue(unknown.gate().items().stream()
                .anyMatch(item -> "学历".equals(item.type()) && "NEAR".equals(item.judgement())
                        && item.note().equals("人工修正：由用户标记为待确认")));

        MatchReportVO met = service.updateJudgement(1L, "1",
                new MatchItemJudgementRequest("MET"));
        assertEquals(100, met.score());
        assertFalse(met.capped());
        assertNull(met.capScore());
        assertNull(met.capReason());
        assertEquals("MET", met.items().get(0).judgement());
        assertEquals("由用户手动确认具备该要求", met.items().get(0).reason());
        assertTrue(met.gate().items().stream()
                .anyMatch(item -> "学历".equals(item.type()) && "MET".equals(item.judgement())
                        && item.note().equals("人工修正：由用户手动确认具备该要求")));
    }

    @Test
    void updateJudgementWithoutProfileSnapshotOrResumeVersionKeepsGatesEmpty() {
        MatchReportEntity report = new MatchReportEntity();
        report.id = 1L;
        report.jobId = JOB_ID;
        report.resumeVersionId = null;
        report.version = 1;
        report.items = "[{\"requirement_id\":\"1\",\"content\":\"Java\",\"req_type\":\"SKILL\","
                + "\"weight\":3,\"judgement\":\"MISSING\"}]";
        report.inputSnapshot = null;
        report.gateScore = null;
        when(matchReportMapper.findById(USER_ID, 1L)).thenReturn(report);
        when(jobMapper.findById(USER_ID, JOB_ID)).thenReturn(job("后端开发工程师", null, null, null));
        when(userMapper.findById(USER_ID)).thenReturn(user(null));
        when(profileMapper.findByUser(USER_ID)).thenReturn(null);
        when(matchReportMapper.updateManualJudgement(report)).thenReturn(1);

        MatchReportVO result = service.updateJudgement(1L, "1",
                new MatchItemJudgementRequest("MET"));

        assertEquals(100, result.score());
        assertEquals(100, result.rawScore());
        assertFalse(result.capped());
        assertNull(result.inputSnapshot().resumeVersion());
        assertTrue(result.inputSnapshot().resumeItemIds().isEmpty());
        assertTrue(result.gate().items().isEmpty());
        assertEquals(0, result.gate().score().compareTo(BigDecimal.ONE));
        verify(resumeMapper, never()).findVersionIncludingArchived(anyLong(), anyLong());
    }

    private MatchReportVO runGenerate(JobEntity job, List<RequirementEntity> requirements,
            UserEntity user, UserProfileEntity profile, String snapshot,
            List<RequirementMatch> matches, boolean manualReview) {
        ResumeVersionEntity version = version(snapshot);
        stubInsertAndFind();
        when(jobMapper.findById(USER_ID, JOB_ID)).thenReturn(job);
        when(requirementMapper.listByJob(USER_ID, JOB_ID)).thenReturn(requirements);
        when(resumeMapper.findCurrentResume(USER_ID)).thenReturn(null);
        when(resumeService.ensureMatchVersion(USER_ID)).thenReturn(version);
        when(userMapper.findById(USER_ID)).thenReturn(user);
        when(profileMapper.findByUser(USER_ID)).thenReturn(profile);
        when(systemSettingsService.manualReviewEnabled()).thenReturn(manualReview);
        when(capabilityMatchEngine.match(anyList(), anyList())).thenReturn(matches);
        return service.generate(JOB_ID, null);
    }

    private void stubInsertAndFind() {
        when(matchReportMapper.insert(any(MatchReportEntity.class))).thenAnswer(invocation -> {
            MatchReportEntity report = invocation.getArgument(0);
            report.id = 1L;
            report.createdAt = LocalDateTime.now();
            savedReport.set(report);
            return 1;
        });
        when(matchReportMapper.findById(USER_ID, 1L)).thenAnswer(invocation -> savedReport.get());
    }

    private static ResumeVersionEntity version(String snapshot) {
        ResumeVersionEntity version = new ResumeVersionEntity();
        version.id = 2L;
        version.userId = USER_ID;
        version.itemSnapshot = snapshot;
        return version;
    }

    private static JobEntity job(String title, String city, String salaryRange, String jobFamily) {
        JobEntity job = new JobEntity();
        job.id = JOB_ID;
        job.userId = USER_ID;
        job.title = title;
        job.city = city;
        job.salaryRange = salaryRange;
        job.jobFamily = jobFamily;
        job.version = 1;
        job.decision = "STASHED";
        return job;
    }

    private static UserEntity user(String city) {
        UserEntity user = new UserEntity();
        user.id = USER_ID;
        user.city = city;
        return user;
    }

    private static UserProfileEntity profile(String degree, String years, String cities,
            String salary, String families, String seniority) {
        UserProfileEntity profile = new UserProfileEntity();
        profile.userId = USER_ID;
        profile.highestDegree = degree;
        profile.yearsExperience = years == null ? null : new BigDecimal(years);
        profile.targetCities = cities;
        profile.expectedSalary = salary;
        profile.targetFamilies = families;
        profile.seniority = seniority;
        return profile;
    }

    private static RequirementEntity requirement(Long id, String content, String type, Integer weight) {
        RequirementEntity entity = new RequirementEntity();
        entity.id = id;
        entity.userId = USER_ID;
        entity.jobId = JOB_ID;
        entity.content = content;
        entity.reqType = type;
        entity.weight = weight;
        entity.confidence = new BigDecimal("0.9000");
        return entity;
    }

    private static RequirementMatch match(double ratio, String evidenceId, String evidenceTitle) {
        return new RequirementMatch(true, false, List.of(), List.of(), List.of(), List.of(),
                List.of(), ratio, evidenceId, evidenceTitle);
    }
}
