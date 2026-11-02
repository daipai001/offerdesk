package com.offerdesk.user.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** 岗位标题归一：职级、括号、Web 前缀不应把同一岗位拆成多个标题簇。 */
class CareerMarketServiceTest {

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
}
