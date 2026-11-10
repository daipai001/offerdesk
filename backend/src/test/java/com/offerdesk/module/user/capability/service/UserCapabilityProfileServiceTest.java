package com.offerdesk.module.user.capability.service;

import com.offerdesk.module.user.capability.domain.entity.CapabilityEntity;
import com.offerdesk.module.user.resume.domain.entity.ResumeEntity;
import com.offerdesk.module.user.resume.domain.entity.ResumeItemEntity;
import com.offerdesk.module.user.capability.mapper.CapabilityEvidenceMapper;
import com.offerdesk.module.user.career.mapper.CareerMarketMapper;
import com.offerdesk.module.user.resume.mapper.ResumeMapper;
import com.offerdesk.module.user.capability.domain.vo.UserCapabilityProfileVO;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.Test;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.Mock;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import com.offerdesk.module.user.career.service.CareerMarketService;
import com.offerdesk.module.user.capability.service.impl.UserCapabilityProfileServiceImpl;

/** 简历能力画像：按条目去重、项目指标提升证据等级。 */
@ExtendWith(MockitoExtension.class)
class UserCapabilityProfileServiceTest {

    @Mock
    private ResumeMapper resumeMapper;

    @Mock
    private CareerMarketMapper careerMarketMapper;

    @Mock
    private CareerMarketService careerMarketService;

    @Mock
    private CapabilityEvidenceMapper evidenceMapper;

    @Mock
    private PlatformTransactionManager transactionManager;

    private UserCapabilityProfileServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new UserCapabilityProfileServiceImpl(resumeMapper, careerMarketMapper,
                careerMarketService, evidenceMapper, transactionManager);
    }

    @Test
    void aggregatesEvidenceWithoutDuplicatingSameItem() {
        ResumeEntity resume = new ResumeEntity();
        resume.id = 21L;
        resume.name = "我的简历";
        when(resumeMapper.findCurrentResume(58L)).thenReturn(resume);

        ResumeItemEntity project = item("PROJECT", "校园小程序", "负责前端与接口联调", "首屏提升 40%");
        ResumeItemEntity skill = item("SKILL", "技能清单", "Java、MySQL、Redis", null);
        when(resumeMapper.listItems(58L, 21L)).thenReturn(List.of(project, skill));

        when(careerMarketService.matchCapabilitiesPerText(org.mockito.ArgumentMatchers.anyList()))
                .thenReturn(List.of(Map.of(1L, 1, 2L, 1), Map.of(1L, 1, 3L, 1)));
        when(careerMarketMapper.listCapabilityCatalog()).thenReturn(List.of(
                capability(1L, "java", "Java"),
                capability(2L, "mysql", "MySQL"),
                capability(3L, "redis", "Redis")));
        when(evidenceMapper.listOverrides(58L)).thenReturn(List.of());
        when(evidenceMapper.findFingerprint(58L)).thenReturn(null);
        when(transactionManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());

        UserCapabilityProfileVO profile = service.profile(58L);

        assertEquals("我的简历", profile.resumeName());
        assertEquals(2, profile.itemCount());
        assertEquals(3, profile.evidenceCount());
        assertEquals(3, profile.capabilities().size());
        assertTrue(profile.excluded().isEmpty());
        var java = profile.capabilities().stream()
                .filter(item -> item.code().equals("java")).findFirst().orElseThrow();
        assertEquals(2, java.evidenceCount());
        assertEquals("STRONG", java.evidenceLevel());
        assertTrue(java.confidence().doubleValue() >= 0.9);
    }

    @Test
    void appliesUserOverridesOnTopOfEvidence() {
        ResumeEntity resume = new ResumeEntity();
        resume.id = 21L;
        resume.name = "我的简历";
        when(resumeMapper.findCurrentResume(58L)).thenReturn(resume);
        when(resumeMapper.listItems(58L, 21L)).thenReturn(List.of(item("SKILL", "技能", "Java", null)));
        when(evidenceMapper.findFingerprint(58L)).thenReturn(null);
        when(careerMarketService.matchCapabilitiesPerText(org.mockito.ArgumentMatchers.anyList()))
                .thenReturn(List.of(Map.of(1L, 1)));
        when(careerMarketMapper.listCapabilityCatalog()).thenReturn(List.of(
                capability(1L, "java", "Java"),
                capability(2L, "mysql", "MySQL")));
        when(transactionManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());

        com.offerdesk.module.user.capability.domain.entity.UserCapabilityOverrideEntity exclude =
                override(1L, "java", "Java", "EXCLUDE");
        com.offerdesk.module.user.capability.domain.entity.UserCapabilityOverrideEntity confirm =
                override(2L, "mysql", "MySQL", "CONFIRM");
        when(evidenceMapper.listOverrides(58L)).thenReturn(List.of(exclude, confirm));

        UserCapabilityProfileVO profile = service.profile(58L);

        assertEquals(List.of("mysql"),
                profile.capabilities().stream()
                        .map(com.offerdesk.module.user.capability.domain.vo.UserCapabilityVO::code).toList());
        assertTrue(profile.capabilities().get(0).confirmed());
        assertEquals(List.of("java"),
                profile.excluded().stream()
                        .map(com.offerdesk.module.user.capability.domain.vo.UserCapabilityVO::code).toList());
    }

    private static ResumeItemEntity item(String category, String title, String content, String metrics) {
        ResumeItemEntity item = new ResumeItemEntity();
        item.category = category;
        item.title = title;
        item.content = content;
        item.metrics = metrics;
        item.skillTags = "[]";
        return item;
    }

    private static CapabilityEntity capability(long id, String code, String name) {
        CapabilityEntity entity = new CapabilityEntity();
        entity.id = id;
        entity.code = code;
        entity.name = name;
        return entity;
    }

    private static com.offerdesk.module.user.capability.domain.entity.UserCapabilityEvidenceEntity evidence(long id,
            String code, String name) {
        com.offerdesk.module.user.capability.domain.entity.UserCapabilityEvidenceEntity row =
                new com.offerdesk.module.user.capability.domain.entity.UserCapabilityEvidenceEntity();
        row.capabilityId = id;
        row.code = code;
        row.name = name;
        row.evidenceLevel = "MEDIUM";
        row.confidence = java.math.BigDecimal.valueOf(0.7);
        row.evidenceCount = 1;
        row.sources = "技能清单";
        return row;
    }

    private static com.offerdesk.module.user.capability.domain.entity.UserCapabilityOverrideEntity override(long id,
            String code, String name, String action) {
        com.offerdesk.module.user.capability.domain.entity.UserCapabilityOverrideEntity row =
                new com.offerdesk.module.user.capability.domain.entity.UserCapabilityOverrideEntity();
        row.capabilityId = id;
        row.code = code;
        row.name = name;
        row.action = action;
        return row;
    }
}
