package com.offerdesk.module.user.job.support;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.offerdesk.module.user.job.domain.entity.JobFamilyRuleEntity;
import com.offerdesk.module.user.job.mapper.JobFamilyRuleMapper;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.Test;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.Mock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

/**
 * 岗位族映射：内置别名必须始终可用；规则表只做补充，且 family 归不到枚举的行要忽略。
 */
@ExtendWith(MockitoExtension.class)
class JobFamilySupportTest {

    @Mock
    private JobFamilyRuleMapper jobFamilyRuleMapper;

    private JobFamilySupport support;

    @BeforeEach
    void setUp() {
        support = new JobFamilySupport(jobFamilyRuleMapper, new ObjectMapper());
    }

    @Test
    void resolvesAliases() {
        assertEquals("TECH", support.resolve("Java 后端开发"));
        assertEquals("DATA", support.resolve("数据分析"));
        assertEquals("PRODUCT", support.resolve("产品经理"));
        assertEquals("OTHER", support.resolve("其他"));
    }

    @Test
    void matchesTargetList() {
        assertTrue(support.matches("TECH", List.of("后端")));
        assertFalse(support.matches("TECH", List.of("设计")));
        assertFalse(support.matches(null, List.of("技术")));
    }

    @Test
    void publishedKeywordsExtendBuiltInAliases() {
        when(jobFamilyRuleMapper.listActive()).thenReturn(List.of(rule("技术", "[\"小程序\",\"flutter\"]")));

        // 「小程序」不在内置别名里，只能来自规则表
        assertEquals("TECH", support.resolve("小程序"));
        assertEquals("TECH", support.resolve("Flutter"));
        // 内置别名不受影响
        assertEquals("TECH", support.resolve("后端"));
    }

    @Test
    void enumCodeFamilyAlsoWorks() {
        when(jobFamilyRuleMapper.listActive()).thenReturn(List.of(rule("DATA", "[\"bi\"]")));
        assertEquals("DATA", support.resolve("BI 工程师"));
    }

    @Test
    void familyOutsideEnumsIsIgnored() {
        when(jobFamilyRuleMapper.listActive()).thenReturn(List.of(rule("互联网", "[\"小程序\"]")));
        assertNull(support.resolve("小程序"));
    }

    @Test
    void brokenRuleTableDoesNotBreakMatching() {
        when(jobFamilyRuleMapper.listActive()).thenThrow(new RuntimeException("db down"));
        assertEquals("TECH", support.resolve("后端"));
        assertNull(support.resolve("小程序"));
    }

    private static JobFamilyRuleEntity rule(String family, String keywords) {
        JobFamilyRuleEntity entity = new JobFamilyRuleEntity();
        entity.family = family;
        entity.keywords = keywords;
        return entity;
    }
}
