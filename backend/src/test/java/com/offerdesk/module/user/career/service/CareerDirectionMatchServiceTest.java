package com.offerdesk.module.user.career.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.offerdesk.module.user.application.domain.entity.ApplicationEntity;
import com.offerdesk.module.user.career.domain.entity.CareerDirectionRow;
import com.offerdesk.module.user.job.domain.entity.JobEntity;
import com.offerdesk.module.user.account.domain.entity.UserProfileEntity;
import com.offerdesk.module.user.application.mapper.ApplicationMapper;
import com.offerdesk.module.user.career.mapper.CareerMarketMapper;
import com.offerdesk.module.user.job.mapper.JobMapper;
import com.offerdesk.module.user.account.mapper.UserProfileMapper;
import com.offerdesk.module.user.job.support.JobFamilySupport;
import com.offerdesk.module.user.career.domain.vo.CareerCapabilitySet;
import com.offerdesk.module.user.career.domain.vo.CareerCapabilityStat;
import com.offerdesk.module.user.career.domain.vo.CareerDirectionMatchVO;
import com.offerdesk.module.user.career.domain.vo.CareerRecommendationVO;
import com.offerdesk.module.user.capability.domain.vo.UserCapabilityProfileVO;
import com.offerdesk.module.user.capability.domain.vo.UserCapabilityVO;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.Test;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.Mock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.when;
import com.offerdesk.module.user.capability.service.UserCapabilityProfileService;
import com.offerdesk.module.user.career.service.impl.CareerDirectionMatchServiceImpl;
import com.offerdesk.module.user.career.config.CareerRuleProperties;

/** 方向匹配：能力覆盖优先，目标岗位族和投递行为做修正；结论来自规则而非 AI。 */
@ExtendWith(MockitoExtension.class)
class CareerDirectionMatchServiceTest {

    @Mock
    private CareerMarketMapper careerMarketMapper;
    @Mock
    private CareerMarketQueryService careerMarketQueryService;
    @Mock
    private CareerMarketService careerMarketService;
    @Mock
    private UserCapabilityProfileService userCapabilityProfileService;
    @Mock
    private UserProfileMapper userProfileMapper;
    @Mock
    private ApplicationMapper applicationMapper;
    @Mock
    private JobMapper jobMapper;
    @Mock
    private JobFamilySupport jobFamilySupport;
    @Mock
    private CareerFeedbackService careerFeedbackService;

    private CareerDirectionMatchServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new CareerDirectionMatchServiceImpl(careerMarketMapper, careerMarketQueryService,
                careerMarketService, userCapabilityProfileService, userProfileMapper,
                applicationMapper, jobMapper, jobFamilySupport, careerFeedbackService,
                new ObjectMapper(), new CareerRuleProperties());
    }

    @Test
    void recommendsBackendWhenCoreCapabilitiesAreCovered() {
        when(userCapabilityProfileService.profile(58L)).thenReturn(new UserCapabilityProfileVO(
                "我的简历", 2, 4, List.of(
                capability("java", "Java", 0.9),
                capability("mysql", "MySQL", 0.9),
                capability("redis", "Redis", 0.9),
                capability("linux", "Linux", 0.8)), List.of()));
        UserProfileEntity profile = new UserProfileEntity();
        profile.targetFamilies = "[\"技术\"]";
        profile.targetCities = "[\"广州\"]";
        profile.expectedSalary = "20-30K";
        profile.seniority = "MID";
        when(userProfileMapper.findByUser(58L)).thenReturn(profile);
        when(careerFeedbackService.feedbackByDirection(58L)).thenReturn(java.util.Map.of());

        when(careerMarketMapper.listDirections()).thenReturn(List.of(
                direction("TECH", "技术研发", null),
                direction("OPERATIONS", "运营", null),
                direction("BACKEND", "后端开发", "TECH"),
                direction("OPERATION", "运营", "OPERATIONS")));
        when(careerMarketQueryService.resolve(null, "TECH", "BACKEND"))
                .thenReturn(set("TECH", "BACKEND",
                        capabilityStat("java", "Java", "CORE"),
                        capabilityStat("mysql", "MySQL", "CORE"),
                        capabilityStat("redis", "Redis", "CORE"),
                        capabilityStat("linux", "Linux", "IMPORTANT")));
        when(careerMarketQueryService.resolve(null, "OPERATIONS", "OPERATION"))
                .thenReturn(set("OPERATIONS", "OPERATION",
                        capabilityStat("content_operation", "内容运营", "CORE")));

        ApplicationEntity application = new ApplicationEntity();
        application.title = "Java 后端开发工程师";
        application.jobFamily = "TECH";
        application.currentStatus = "OFFER";
        when(applicationMapper.list(eq(58L), isNull(), isNull(), isNull(), isNull(), isNull(),
                any(LocalDateTime.class), isNull(), isNull(), eq(500)))
                .thenReturn(List.of(application));
        when(jobMapper.listForCareerPicker(58L, null, 500)).thenReturn(List.of(job("Java 后端开发工程师")));
        when(careerMarketService.classifyJob("Java 后端开发工程师", "TECH"))
                .thenReturn(new CareerMarketService.JobClassification("TECH", "BACKEND", "UNKNOWN"));
        when(jobFamilySupport.resolve("技术")).thenReturn("TECH");

        CareerRecommendationVO result = service.recommend(58L);

        assertEquals(2, result.items().size());
        assertEquals(List.of("BACKEND", "OPERATION"),
                result.items().stream().map(CareerDirectionMatchVO::directionCode).toList());
        CareerDirectionMatchVO backend = result.items().get(0);
        assertEquals("MAIN", backend.category());
        assertEquals("主线", backend.categoryLabel());
        assertEquals(3, backend.coreCovered());
        assertEquals(3, backend.coreTotal());
        assertEquals(1, backend.importantCovered());
        assertTrue(backend.score() >= 85);
        assertFalse(backend.accumulating());
        assertEquals(1, backend.userJobCount());
        assertTrue(backend.reasons().stream().anyMatch(text -> text.contains("目标岗位族")));
    }

    private static UserCapabilityVO capability(String code, String name, double confidence) {
        return new UserCapabilityVO(code, name, "STRONG",
                BigDecimal.valueOf(confidence), 2, List.of("项目"), false);
    }

    private static CareerCapabilityStat capabilityStat(String code, String name, String tier) {
        return new CareerCapabilityStat(code, name, tier, "OBSERVED", 20, BigDecimal.ONE, BigDecimal.ONE);
    }

    private static CareerCapabilitySet set(String family, String direction,
            CareerCapabilityStat... capabilities) {
        return new CareerCapabilitySet("CLUSTER", family, direction, 1L, 20, "OBSERVED",
                List.of(capabilities));
    }

    private static CareerDirectionRow direction(String code, String name, String parent) {
        CareerDirectionRow row = new CareerDirectionRow();
        row.code = code;
        row.name = name;
        row.parentCode = parent;
        return row;
    }

    private static JobEntity job(String title) {
        JobEntity job = new JobEntity();
        job.id = 1L;
        job.title = title;
        job.jobFamily = "TECH";
        job.parseStatus = "PARSED";
        job.city = "广州";
        job.salaryRange = "20-30K";
        return job;
    }
}
