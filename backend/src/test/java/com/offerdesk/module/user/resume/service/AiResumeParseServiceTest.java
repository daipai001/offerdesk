package com.offerdesk.module.user.resume.service;

import com.offerdesk.common.ai.config.AiProperties;
import com.offerdesk.module.user.resume.domain.dto.ResumeImportItem;
import com.offerdesk.module.user.resume.support.ResumeTextParser;
import java.lang.reflect.Method;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AiResumeParseServiceTest {

    @Test
    void mergesSplitFragmentsIntoTheirExperience() throws Exception {
        AiResumeParseService service = new AiResumeParseService(null, new AiProperties());
        Method consolidate = AiResumeParseService.class.getDeclaredMethod("consolidate", List.class);
        consolidate.setAccessible(true);

        List<ResumeImportItem> input = List.of(
                new ResumeImportItem("PROJECT", "男 | [手机号已脱敏] | [邮箱已脱敏]",
                        "男 | [手机号已脱敏] | [邮箱已脱敏]", null, List.of()),
                new ResumeImportItem("INTERNSHIP", "广州嘉旭软件开发有限公司 职责",
                        "AI 全栈开发工程师", null, List.of()),
                new ResumeImportItem("INTERNSHIP", "项目简介",
                        "景区地图管理平台，面向景区与游乐园提供地图数字化管理服务。", null, List.of()),
                new ResumeImportItem("INTERNSHIP", "技术栈",
                        "Vue3 + Vite + Pinia + Element Plus + 天地图 API", null, List.of("Vue3")),
                new ResumeImportItem("INTERNSHIP", "耗时降低约 35%",
                        "解决高并发场景下瓦片加载闪烁与空白问题。", "35%", List.of("高并发")),
                new ResumeImportItem("PROJECT", "茗享—AI 赋能的广东品茗平台 职责",
                        "全栈开发 2026.02 - 2026.05", null, List.of()),
                new ResumeImportItem("PROJECT", "技术栈",
                        "Vue3 + SpringBoot + MySQL + Redis", null, List.of("SpringBoot")),
                new ResumeImportItem("PROJECT", "AI 智能对话与推荐引擎",
                        "接入大语言模型 API 构建知识问答与推荐助手。", null, List.of()));

        @SuppressWarnings("unchecked")
        List<ResumeImportItem> merged = (List<ResumeImportItem>) consolidate.invoke(service, input);

        assertEquals(2, merged.size());
        ResumeImportItem internship = merged.get(0);
        assertEquals("INTERNSHIP", internship.category());
        assertTrue(internship.title().contains("广州嘉旭软件开发有限公司"));
        assertTrue(internship.title().contains("AI 全栈开发工程师"));
        assertTrue(internship.content().contains("景区地图管理平台"));
        assertTrue(internship.content().contains("Vue3"));
        assertTrue(internship.content().contains("高并发"));
        assertEquals("35%", internship.metrics());

        ResumeImportItem project = merged.get(1);
        assertEquals("PROJECT", project.category());
        assertTrue(project.title().contains("茗享"));
        assertTrue(project.content().contains("SpringBoot"));
        assertTrue(project.content().contains("AI 智能对话"));
    }

    @Test
    void ruleParserOutputIsConsolidatedIntoWholeExperiences() {
        ResumeTextParser parser = new ResumeTextParser();
        AiResumeParseService service = new AiResumeParseService(null, new AiProperties());
        String text = """
                教育经历
                广州软件学院 本科 信息管理与信息系统 2023 - 2027
                工作经历
                广州嘉旭软件开发有限公司 职责：AI 全栈开发工程师
                项目简介：景区地图管理平台，面向景区与游乐园提供地图数字化管理服务。
                技术栈：Vue3 + Vite + Pinia + Element Plus + 天地图 API + Axios
                官网独立开发与交付：独立负责项目官网全部页面开发，适配 PC 与移动端多分辨率。
                天地图 API 集成与切图逻辑优化：封装天地图瓦片加载模块，优化切图层级计算与缓存策略，地图首屏渲染耗时降低约 35%。
                项目经历
                茗享—AI 赋能的广东品茗平台 职责：全栈开发
                技术栈：Vue3 + SpringBoot + MySQL + Redis
                AI 智能对话与推荐引擎：接入大语言模型 API 构建知识问答与推荐助手。
                专业技能
                熟练掌握 HTML5、CSS3、JavaScript
                请求与防抖、节流优化
                精通 Vue2 / Vue3 全家桶
                荣誉奖项
                中国国际大学生创新大赛省赛三等奖
                挑战杯省赛三等奖
                校辩论队队长
                """;

        List<ResumeImportItem> merged = service.consolidateForImport(parser.parse(text));

        assertEquals(4, merged.size());
        ResumeImportItem internship = merged.get(0);
        assertEquals("INTERNSHIP", internship.category());
        assertEquals("广州嘉旭软件开发有限公司 · AI 全栈开发工程师", internship.title());
        assertTrue(internship.content().contains("景区地图管理平台"));
        assertTrue(internship.content().contains("天地图"));
        assertTrue(internship.content().contains("35%"));
        assertFalse(internship.content().contains("广州嘉旭软件开发有限公司"), "正文不应重复标题里的公司名");

        ResumeImportItem project = merged.get(1);
        assertEquals("PROJECT", project.category());
        assertEquals("茗享—AI 赋能的广东品茗平台 · 全栈开发", project.title());
        assertTrue(project.content().contains("SpringBoot"));
        assertTrue(project.content().contains("AI 智能对话与推荐引擎"));

        ResumeImportItem skill = merged.get(2);
        assertEquals("SKILL", skill.category());
        assertEquals("技能清单", skill.title());
        assertTrue(skill.content().contains("JavaScript"));
        assertTrue(skill.content().contains("Vue2 / Vue3"));

        ResumeImportItem award = merged.get(3);
        assertEquals("AWARD", award.category());
        assertEquals("荣誉与奖项", award.title());
        assertTrue(award.content().contains("中国国际大学生创新大赛"));
        assertTrue(award.content().contains("挑战杯"));
        assertTrue(award.content().contains("校辩论队队长"));

        assertTrue(merged.stream().noneMatch(item -> item.title().contains("广州软件学院")), "教育经历不应进入能力库");
    }
}
