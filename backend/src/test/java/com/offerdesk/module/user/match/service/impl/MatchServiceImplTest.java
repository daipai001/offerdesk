package com.offerdesk.module.user.match.service.impl;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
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
import com.offerdesk.module.user.match.domain.entity.MatchReportEntity;
import com.offerdesk.module.user.match.domain.vo.MatchReportVO;
import com.offerdesk.module.user.match.mapper.MatchReportMapper;
import com.offerdesk.module.user.match.support.CapabilityMatchEngine;
import com.offerdesk.module.user.resume.domain.entity.ResumeVersionEntity;
import com.offerdesk.module.user.resume.mapper.ResumeMapper;
import com.offerdesk.module.user.resume.service.ResumeService;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

/**
 * 匹配服务 golden cases：最终分、门槛选择、封顶分。
 *
 * <p>这些用例直接覆盖用户看到的分数，不再只测解析 helper。</p>
 */
@ExtendWith(MockitoExtension.class)
class MatchServiceImplTest {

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

    @BeforeEach
    void setUp() {
        ObjectMapper objectMapper = new ObjectMapper()
                .setPropertyNamingStrategy(PropertyNamingStrategies.SNAKE_CASE)
                .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
        service = new MatchServiceImpl(jobMapper, requirementMapper, resumeMapper, resumeService,
                matchReportMapper, userMapper, profileMapper, familySupport, systemSettingsService,
                capabilityMatchEngine, new MatchRuleProperties(), objectMapper);
        RequestContext.setUserId(USER_ID);
    }

    @AfterEach
    void tearDown() {
        RequestContext.clear();
    }

    @Test
    void partialCoverageProducesWeightedScoreWithoutCap() {
        RequirementEntity java = requirement(1L, "熟悉 Java", "SKILL", 3);
        stubBase(List.of(java), profile("BACHELOR", null), List.of(match(0.5)));

        MatchReportVO report = service.generate(JOB_ID, null);

        assertEquals(65, report.rawScore());
        assertEquals(65, report.score());
        assertFalse(report.capped());
        assertEquals(0.5, report.coverage().ratio().doubleValue());
        assertTrue(report.gate().items().stream()
                .anyMatch(item -> "岗位族".equals(item.type()) && "MET".equals(item.judgement())));
    }

    @Test
    void educationFailureCapsScoreAtSixty() {
        RequirementEntity bachelor = requirement(1L, "本科及以上", "EDUCATION", 3);
        List<RequirementEntity> requirements = List.of(
                bachelor,
                requirement(2L, "Java", "SKILL", 3),
                requirement(3L, "Spring", "SKILL", 3),
                requirement(4L, "MySQL", "SKILL", 3),
                requirement(5L, "Redis", "SKILL", 3));
        stubBase(requirements, profile("HIGH_SCHOOL", null),
                List.of(match(1.0), match(1.0), match(1.0), match(1.0), match(1.0)));

        MatchReportVO report = service.generate(JOB_ID, null);

        // 学历 FAIL，但其他要求覆盖足够高，原始分超过 60，触发封顶。
        assertEquals(64, report.rawScore());
        assertEquals(60, report.score());
        assertTrue(report.capped());
        assertEquals(60, report.capScore());
        assertEquals("GATE_FAIL", report.capReason());
        assertTrue(report.gate().items().stream()
                .anyMatch(item -> "学历".equals(item.type()) && "FAIL".equals(item.judgement())));
    }

    @Test
    void educationNearCapsScoreAtSeventyFive() {
        RequirementEntity bachelor = requirement(1L, "本科及以上", "EDUCATION", 3);
        List<RequirementEntity> requirements = List.of(
                bachelor,
                requirement(2L, "Java", "SKILL", 3),
                requirement(3L, "Spring", "SKILL", 3),
                requirement(4L, "MySQL", "SKILL", 3),
                requirement(5L, "Redis", "SKILL", 3));
        stubBase(requirements, profile("ASSOCIATE", null),
                List.of(match(1.0), match(1.0), match(1.0), match(1.0), match(1.0)));

        MatchReportVO report = service.generate(JOB_ID, null);

        // ASSOCIATE 比 BACHELOR 低一档，判 NEAR；其他要求覆盖足够高，触发 75 封顶。
        assertEquals(82, report.rawScore());
        assertEquals(75, report.score());
        assertTrue(report.capped());
        assertEquals("GATE_NEAR", report.capReason());
    }

    @Test
    void preferredEducationDoesNotOverrideHardEducationRequirement() {
        RequirementEntity preferredMaster = requirement(1L, "硕士优先", "EDUCATION", 1);
        RequirementEntity requiredBachelor = requirement(2L, "本科及以上", "EDUCATION", 3);
        stubBase(List.of(preferredMaster, requiredBachelor), profile("BACHELOR", null),
                List.of(match(1.0), match(1.0)));

        MatchReportVO report = service.generate(JOB_ID, null);

        assertEquals(100, report.score());
        assertFalse(report.capped());
        assertTrue(report.gate().items().stream()
                .anyMatch(item -> "学历".equals(item.type()) && "MET".equals(item.judgement())));
        assertFalse(report.gate().items().stream()
                .anyMatch(item -> "学历".equals(item.type()) && "FAIL".equals(item.judgement())));
    }

    @Test
    void experienceRangeUsesLowerBoundForGate() {
        RequirementEntity experience = requirement(1L, "3-5年 Java 开发经验", "EXPERIENCE", 3);
        stubBase(List.of(experience), profile("BACHELOR", "3"), List.of(match(1.0)));

        MatchReportVO report = service.generate(JOB_ID, null);

        // 3-5 年要求至少 3 年；画像 3 年应满足，而不是按 5 年判 FAIL。
        assertEquals(100, report.score());
        assertFalse(report.capped());
        assertTrue(report.gate().items().stream()
                .anyMatch(item -> "经验".equals(item.type()) && "MET".equals(item.judgement())));
    }

    @Test
    void preferredExperienceIsNotHardGate() {
        RequirementEntity preferred = requirement(1L, "5 年以上经验优先", "EXPERIENCE", 3);
        stubBase(List.of(preferred), profile("BACHELOR", "2"), List.of(match(1.0)));

        MatchReportVO report = service.generate(JOB_ID, null);

        assertFalse(report.capped());
        assertEquals(100, report.score());
        assertFalse(report.gate().items().stream()
                .anyMatch(item -> "经验".equals(item.type())));
    }

    @Test
    void preferredLanguageIsNotHardGate() {
        RequirementEntity preferred = requirement(1L, "英语流利优先", "SKILL", 3);
        stubBase(List.of(preferred), profile("BACHELOR", "3"), List.of(match(1.0)));

        MatchReportVO report = service.generate(JOB_ID, null);

        assertFalse(report.capped());
        assertEquals(100, report.score());
        assertFalse(report.gate().items().stream()
                .anyMatch(item -> "语言".equals(item.type())));
    }

    @Test
    void manualEducationMetRemovesCapAndUpdatesGate() {
        RequirementEntity bachelor = requirement(1L, "本科及以上", "EDUCATION", 3);
        List<RequirementEntity> requirements = List.of(
                bachelor,
                requirement(2L, "Java", "SKILL", 3),
                requirement(3L, "Spring", "SKILL", 3),
                requirement(4L, "MySQL", "SKILL", 3),
                requirement(5L, "Redis", "SKILL", 3));
        stubBase(requirements, profile("ASSOCIATE", null),
                List.of(match(1.0), match(1.0), match(1.0), match(1.0), match(1.0)));
        com.offerdesk.module.user.resume.domain.entity.ResumeVersionEntity version =
                new com.offerdesk.module.user.resume.domain.entity.ResumeVersionEntity();
        version.id = 2L;
        version.userId = USER_ID;
        version.itemSnapshot = "[]";
        when(resumeMapper.findVersionIncludingArchived(USER_ID, 2L)).thenReturn(version);
        when(matchReportMapper.updateManualJudgement(any(MatchReportEntity.class))).thenReturn(1);

        MatchReportVO generated = service.generate(JOB_ID, null);
        assertEquals(75, generated.score());

        MatchReportVO updated = service.updateJudgement(
                Long.parseLong(generated.id()), "1",
                new com.offerdesk.module.user.match.domain.dto.MatchItemJudgementRequest("MET"));

        assertFalse(updated.capped());
        assertEquals(100, updated.score());
        assertTrue(updated.gate().items().stream()
                .anyMatch(item -> "学历".equals(item.type()) && "MET".equals(item.judgement())));
    }

    private void stubBase(List<RequirementEntity> requirements, UserProfileEntity profile,
            List<CapabilityMatchEngine.RequirementMatch> matches) {
        JobEntity job = new JobEntity();
        job.id = JOB_ID;
        job.userId = USER_ID;
        job.title = "后端开发工程师";
        job.jobFamily = "TECH";
        job.version = 1;

        UserEntity user = new UserEntity();
        user.id = USER_ID;

        ResumeVersionEntity version = new ResumeVersionEntity();
        version.id = 2L;
        version.userId = USER_ID;
        version.itemSnapshot = "[]";

        when(jobMapper.findById(USER_ID, JOB_ID)).thenReturn(job);
        when(requirementMapper.listByJob(USER_ID, JOB_ID)).thenReturn(requirements);
        when(userMapper.findById(USER_ID)).thenReturn(user);
        when(profileMapper.findByUser(USER_ID)).thenReturn(profile);
        when(resumeService.ensureMatchVersion(USER_ID)).thenReturn(version);
        when(systemSettingsService.manualReviewEnabled()).thenReturn(false);
        when(familySupport.matches(eq("TECH"), anyList())).thenReturn(true);
        when(familySupport.textOf("TECH")).thenReturn("技术");
        when(capabilityMatchEngine.match(anyList(), anyList())).thenReturn(matches);

        AtomicReference<MatchReportEntity> saved = new AtomicReference<>();
        when(matchReportMapper.insert(any(MatchReportEntity.class))).thenAnswer(invocation -> {
            MatchReportEntity report = invocation.getArgument(0);
            report.id = 1L;
            report.createdAt = LocalDateTime.now();
            saved.set(report);
            return 1;
        });
        when(matchReportMapper.findById(USER_ID, 1L)).thenAnswer(invocation -> saved.get());
    }

    private static UserProfileEntity profile(String degree, String years) {
        UserProfileEntity profile = new UserProfileEntity();
        profile.userId = USER_ID;
        profile.highestDegree = degree;
        profile.yearsExperience = years == null ? null : new java.math.BigDecimal(years);
        profile.targetFamilies = "[\"技术\"]";
        return profile;
    }

    private static RequirementEntity requirement(long id, String content, String type, int weight) {
        RequirementEntity entity = new RequirementEntity();
        entity.id = id;
        entity.userId = USER_ID;
        entity.jobId = JOB_ID;
        entity.content = content;
        entity.reqType = type;
        entity.weight = weight;
        entity.confidence = new java.math.BigDecimal("0.9000");
        return entity;
    }

    private static CapabilityMatchEngine.RequirementMatch match(double ratio) {
        return new CapabilityMatchEngine.RequirementMatch(true, false,
                List.of(), List.of(), List.of(), List.of(), List.of(), ratio, null, null);
    }
}
