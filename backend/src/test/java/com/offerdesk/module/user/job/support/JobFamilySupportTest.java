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
 * 岗位族映射：数据库规则优先，可覆盖内置别名；内置表始终作为兜底。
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
    void ambiguousTitlesFollowDeclaredOrder() {
        // 顺序即优先级：DATA -> OPERATION -> TECH -> PRODUCT -> DESIGN -> SALES -> OTHER
        // 这些断言把顺序锁死，防止有人调换数组顺序导致分类漂移
        assertEquals("DATA", support.resolve("\u6570\u636e\u5f00\u53d1"));
        assertEquals("OPERATION", support.resolve("\u4ea7\u54c1\u8fd0\u8425"));
        assertEquals("OPERATION", support.resolve("\u5e02\u573a\u8fd0\u8425"));
        assertEquals("TECH", support.resolve("\u540e\u7aef\u5f00\u53d1"));
        assertEquals("DESIGN", support.resolve("\u8bbe\u8ba1\u5e08"));
        assertEquals("SALES", support.resolve("\u9500\u552e\u7ecf\u7406"));
    }

    @Test
    void catalogOrderIsStable() {
        assertEquals("DATA", JobFamilyCatalog.families().get(0).code());
        assertEquals("OTHER", JobFamilyCatalog.families()
                .get(JobFamilyCatalog.families().size() - 1).code());
        assertEquals("\u6280\u672f", JobFamilyCatalog.byCode("TECH").name());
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

    @Test
    void databaseRuleOverridesBuiltInAlias() {
        when(jobFamilyRuleMapper.listActive()).thenReturn(List.of(rule("DATA", "[\"后端\"]")));

        // 运营把「后端」改归到数据族后，应覆盖内置的 TECH。
        assertEquals("DATA", support.resolve("后端开发"));
    }

    @Test
    void asciiAliasesRequireWordBoundary() {
        // 不能因为 maintain 里有 ai、build 里有 ui、scenarios 里有 ios 就误判岗位族。
        assertNull(support.resolve("maintain"));
        assertNull(support.resolve("build"));
        assertNull(support.resolve("scenarios"));
        assertEquals("DATA", support.resolve("AI 工程师"));
        assertEquals("DESIGN", support.resolve("UI 设计师"));
    }

    private static JobFamilyRuleEntity rule(String family, String keywords) {
        JobFamilyRuleEntity entity = new JobFamilyRuleEntity();
        entity.family = family;
        entity.keywords = keywords;
        return entity;
    }
}
