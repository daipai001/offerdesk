package com.offerdesk.module.user.job.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JobParseServiceTest {

    @Test
    void mergesRequirementsBrokenByPdfLineBreaks() {
        JobParseService service = new JobParseService();
        String jd = """
                岗位要求：
                1、掌握至少一门语言（Java/Python/Go/
                JavaScript/TypeScript），熟悉主流框架；
                2、了解基本前端知识，有完整项目经历（课设、
                个人项目、开源均可）；
                3、熟悉数据库、HTTP、RESTful API、Git；
                4、熟练使用AI编程工具（Claude Code、Codex
                等），能讲清楚怎么用它提升效率；
                5、学习能力强，对新技术保持好奇心；
                6、自驱，对技术有热情。
                加分项：
                1、有 AI 相关开发经验。
                """;

        JobParseService.ParseResult result = service.parse(jd, null);

        assertEquals(6, result.requirements().size());
        assertEquals("掌握至少一门语言（Java/Python/Go/JavaScript/TypeScript），熟悉主流框架",
                result.requirements().get(0).content());
        assertTrue(result.requirements().get(1).content().contains("个人项目、开源均可"));
        assertTrue(result.requirements().get(3).content().contains("Claude Code、Codex等"));
    }

    @Test
    void ignoresJobStatusLineAsTitle() {
        JobParseService service = new JobParseService();
        String jd = """
                该职位位于5日内新发布
                全栈开发工程师 120-150元/天
                岗位要求：
                1、熟悉 Java；
                2、熟悉 MySQL；
                3、熟悉 Redis。
                """;

        JobParseService.ParseResult result = service.parse(jd, null);

        assertEquals("全栈开发工程师", result.title());
    }

    @Test
    void extractsCityOutsideLegacyShortList() {
        // 旧常量只有 63 个城市，莆田不在其中；改造后应能从城市字典命中
        JobParseService service = new JobParseService();
        String jd = """
                高级 Java 开发工程师
                工作地点：莆田
                岗位职责：
                1、负责后端服务开发；
                2、参与系统设计。
                任职要求：
                1、熟悉 Java；
                2、熟悉 MySQL。
                """;

        JobParseService.ParseResult result = service.parse(jd, null);

        assertEquals("莆田", result.city());
    }

    @Test
    void preferredClauseDoesNotDowngradeCoreRequirement() {
        JobParseService service = new JobParseService();
        String jd = """
                岗位要求：
                1、熟悉 Java，有微服务经验优先；
                2、有 AI 开发经验优先。
                """;

        JobParseService.ParseResult result = service.parse(jd, null);

        assertEquals(2, result.requirements().size());
        assertEquals(3, result.requirements().get(0).weight());
        assertEquals(1, result.requirements().get(1).weight());
    }

    @Test
    void strongClauseUpgradesManualRequirement() {
        JobParseService service = new JobParseService();
        assertEquals(3, service.weightOf("必须熟悉 Java"));
        assertEquals(3, service.weightOf("精通 Java，了解 Python"));
        assertEquals(1, service.weightOf("有 AI 开发经验优先"));
        assertEquals(1, service.weightOf("熟悉 Java，有微服务经验优先"));
    }

    @Test
    void parsesEnglishRequirementSection() {
        JobParseService service = new JobParseService();
        String jd = """
                Senior Backend Engineer
                Requirements:
                - Bachelor's degree or above
                - 3+ years of Java experience
                - Experience with Spring Boot and MySQL
                Benefits:
                - Health insurance
                """;

        JobParseService.ParseResult result = service.parse(jd, null);

        assertEquals(3, result.requirements().size());
        assertEquals("EDUCATION", result.requirements().get(0).reqType());
        assertEquals("EXPERIENCE", result.requirements().get(1).reqType());
        assertEquals("SKILL", result.requirements().get(2).reqType());
    }

    @Test
    void parsesEnglishHeaderLabels() {
        JobParseService service = new JobParseService();
        String jd = """
                Company: Acme Technologies
                Job Title: Senior Backend Engineer
                Location: Shanghai
                Salary: 20-35K
                Requirements:
                - Bachelor's degree or above
                - 3+ years of Java experience
                """;

        JobParseService.ParseResult result = service.parse(jd, null);

        assertEquals("Acme Technologies", result.company());
        assertEquals("Senior Backend Engineer", result.title());
        assertEquals("上海", result.city());
        assertEquals("20-35K", result.salaryRange());
        assertEquals("TECH", result.jobFamily());
    }
}
