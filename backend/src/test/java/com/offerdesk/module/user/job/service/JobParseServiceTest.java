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
}
