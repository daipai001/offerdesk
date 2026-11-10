package com.offerdesk.module.user.career.service;

import com.offerdesk.module.user.capability.domain.entity.CapabilityAliasEntity;
import com.offerdesk.module.user.career.mapper.CareerMarketMapper;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.Test;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.Mock;
import org.springframework.transaction.PlatformTransactionManager;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

/** 岗位标题归一：职级、括号、Web 前缀不应把同一岗位拆成多个标题簇。 */
@ExtendWith(MockitoExtension.class)
class CareerMarketServiceTest {

    @Mock
    private CareerMarketMapper careerMarketMapper;

    @Mock
    private PlatformTransactionManager transactionManager;

    private CareerMarketService service;

    @BeforeEach
    void setUp() {
        service = new CareerMarketService(careerMarketMapper, transactionManager);
    }

    @Test
    void normalizesSeniorityAndWebPrefix() {
        assertEquals("前端开发工程师", CareerMarketService.normalizeTitle("高级前端开发工程师"));
        assertEquals("前端开发工程师", CareerMarketService.normalizeTitle("Web 前端开发工程师"));
        assertEquals("java后端开发工程师", CareerMarketService.normalizeTitle("Java 后端开发工程师（急聘）"));
        assertEquals("数据分析师", CareerMarketService.normalizeTitle("资深 数据分析师"));
    }

    @Test
    void keepsBusinessKeywords() {
        assertEquals("产品实习", CareerMarketService.normalizeTitle("产品实习生"));
        assertEquals("ai产品经理", CareerMarketService.normalizeTitle("AI 产品经理"));
        assertEquals("测试开发工程师", CareerMarketService.normalizeTitle("测试开发工程师"));
    }

    @Test
    void doesNotMatchJavaInsideJavascript() {
        when(careerMarketMapper.listAliases()).thenReturn(List.of(
                alias(1L, "java", "Java"),
                alias(2L, "javascript", "JavaScript")));
        when(careerMarketMapper.listCapabilities()).thenReturn(List.of());

        List<java.util.Map<Long, Integer>> result =
                service.matchCapabilitiesPerText(List.of("精通 JavaScript"));

        assertEquals(1, result.size());
        assertFalse(result.get(0).containsKey(1L));
        assertTrue(result.get(0).containsKey(2L));
    }

    @Test
    void matchesMultiWordAliasInCompactText() {
        when(careerMarketMapper.listAliases()).thenReturn(List.of(
                alias(1L, "spring boot", "Spring Boot")));
        when(careerMarketMapper.listCapabilities()).thenReturn(List.of());

        List<java.util.Map<Long, Integer>> result =
                service.matchCapabilitiesPerText(List.of("熟悉 SpringBoot"));

        assertTrue(result.get(0).containsKey(1L));
    }

    @Test
    void keepsUnknownJobsPendingButAssignsExplicitOtherToGeneral() {
        CareerMarketService.JobClassification unknown =
                service.classifyJob("神秘岗位", null);
        assertEquals("OTHER", unknown.familyCode());
        org.junit.jupiter.api.Assertions.assertNull(unknown.directionCode());

        CareerMarketService.JobClassification general =
                service.classifyJob("综合管理岗", null);
        assertEquals("GENERAL", general.directionCode());

        CareerMarketService.JobClassification marketing =
                service.classifyJob("市场专员", "SALES");
        assertEquals("MARKETING_SALES", marketing.familyCode());
        assertEquals("MARKETING", marketing.directionCode());
    }

    private static CapabilityAliasEntity alias(long id, String normalized, String name) {
        CapabilityAliasEntity entity = new CapabilityAliasEntity();
        entity.capabilityId = id;
        entity.normalizedAlias = normalized;
        entity.name = name;
        return entity;
    }
}
