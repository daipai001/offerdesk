package com.offerdesk.module.user.career.service;

import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 方向分类的金标准：规则表可以调整，但这些代表性标题的归类不能被无意改坏。
 * 旧 if-else 迁移对比已在规则稳定后移除，这里保留最小行为基线。
 */
class DirectionClassificationTest {

    private final CareerMarketService service = new CareerMarketService(null, null);

    @Test
    void classifiesRepresentativeTitles() {
        assertClassification("产品运营", null, "OPERATIONS", "OPERATION");
        assertClassification("产品经理", null, "PRODUCT_DESIGN", "PRODUCT");
        assertClassification("高级 Java 开发工程师", null, "TECH", "BACKEND");
        assertClassification("数据分析师", null, "TECH", "DATA_ANALYST");
        assertClassification("前端开发工程师", null, "TECH", "FRONTEND");
        assertClassification("护士", null, "EDUCATION_HEALTH", "HEALTHCARE");
        assertClassification("其他", null, "OTHER", "GENERAL");
    }

    @Test
    void titleKeywordOverridesIncomingFamily() {
        assertClassification("Java 开发工程师", "MARKETING_SALES", "TECH", "BACKEND");
    }

    @Test
    void unknownTitleFallsBackToOtherWithoutDirection() {
        assertClassification("完全未知岗位", null, "OTHER", null);
    }

    private void assertClassification(String title, String family,
            String expectedFamily, String expectedDirection) {
        CareerMarketService.JobClassification actual = service.classifyJob(title, family);
        String message = "分类不一致：title=" + title + ", family=" + family;
        assertEquals(expectedFamily, actual.familyCode(), message + " (family)");
        assertEquals(expectedDirection, actual.directionCode(), message + " (direction)");
    }
}
