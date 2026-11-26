package com.offerdesk.module.user.career.service;

import com.offerdesk.module.user.career.support.DirectionRuleCatalog;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 规则表迁移的等价性验证：同一条标题，新实现（data/direction-rules.json）
 * 与旧实现（if-else）必须给出完全相同的 family / direction / seniority。
 *
 * <p>旧实现 {@code classifyLegacy} 仅在此测试中使用；确认稳定后可连同本测试一起删除，
 * 再补一组"标题 → 期望分类"的金标准测试。
 */
class DirectionRuleEquivalenceTest {

    private final CareerMarketService service = new CareerMarketService(null, null);

    @Test
    void everyKeywordProducesSameResultAsLegacy() {
        int checked = 0;
        for (DirectionRuleCatalog.Rule rule : DirectionRuleCatalog.rules()) {
            for (String keyword : rule.keywords()) {
                assertSameAsLegacy(keyword, null);
                checked++;
            }
        }
        assertEquals(125, checked, "规则关键词数量变化，请确认 direction-rules.json");
    }

    @Test
    void realisticTitlesProduceSameResultAsLegacy() {
        List<String> titles = List.of(
                "高级 Java 开发工程师", "后端开发", "Java 架构师", "全栈工程师", "服务端研发",
                "前端开发工程师", "React 开发", "小程序开发", "Web 开发",
                "测试工程师", "QA 工程师", "自动化测试",
                "算法工程师", "大模型应用开发", "机器学习工程师", "AI 工程师",
                "数据分析师", "数据开发工程师", "数仓工程师", "ETL 工程师",
                "产品经理", "AI 产品经理", "产品运营", "内容运营", "新媒体运营", "用户增长",
                "UI 设计师", "交互设计师", "视觉设计师", "平面设计",
                "销售经理", "大客户销售", "商务拓展", "市场专员", "品牌经理", "公关经理",
                "HRBP", "招聘专员", "薪酬绩效专员", "行政助理", "法务专员",
                "风控专员", "财务分析师", "会计", "审计专员", "投资经理",
                "采购专员", "供应链经理", "物流主管", "生产主管", "质量工程师", "工艺工程师",
                "高中教师", "课程顾问", "教研员", "护士", "临床医生", "健康管理师",
                "综合管理岗", "其他", "管培生", "实习生", "");
        for (String title : titles) {
            assertSameAsLegacy(title, null);
            assertSameAsLegacy(title, "TECH");
            assertSameAsLegacy(title, "OTHER");
            assertSameAsLegacy(title, "DATA");
        }
    }

    private void assertSameAsLegacy(String title, String family) {
        CareerMarketService.Classification expected = service.classifyLegacy(title, family);
        CareerMarketService.JobClassification actual = service.classifyJob(title, family);
        String message = "分类不一致：title=" + title + ", family=" + family;
        assertEquals(expected.familyCode(), actual.familyCode(), message + " (family)");
        assertEquals(expected.directionCode(), actual.directionCode(), message + " (direction)");
        assertEquals(expected.seniority(), actual.seniority(), message + " (seniority)");
    }
}
