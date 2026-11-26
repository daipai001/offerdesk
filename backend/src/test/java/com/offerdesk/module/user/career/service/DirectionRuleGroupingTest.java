package com.offerdesk.module.user.career.service;

import com.offerdesk.module.user.career.domain.entity.DirectionRuleRow;
import com.offerdesk.module.user.career.support.DirectionRuleCatalog;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 数据库规则行按下标分组后，必须与 JSON 里的规则完全一致。 */
class DirectionRuleGroupingTest {

    @Test
    void groupingReproducesJsonRulesExactly() {
        List<DirectionRuleRow> rows = new ArrayList<>();
        for (DirectionRuleCatalog.Rule rule : DirectionRuleCatalog.rules()) {
            for (String keyword : rule.keywords()) {
                rows.add(row(rule.priority(), rule.direction(), rule.family(), keyword));
            }
        }
        assertEquals(DirectionRuleCatalog.rules(), CareerMarketService.toRules(rows));
    }

    @Test
    void sortsByPriorityRegardlessOfInputOrder() {
        List<DirectionRuleRow> rows = new ArrayList<>(List.of(
                row(20, "PRODUCT", "PRODUCT_DESIGN", "产品经理"),
                row(10, "OPERATION", "OPERATIONS", "产品运营"),
                row(30, "OPERATION", "OPERATIONS", "运营")));
        Collections.reverse(rows);

        List<DirectionRuleCatalog.Rule> rules = CareerMarketService.toRules(rows);

        assertEquals(List.of(10, 20, 30), rules.stream()
                .map(DirectionRuleCatalog.Rule::priority).toList());
    }

    @Test
    void skipsIncompleteRows() {
        List<DirectionRuleRow> rows = new ArrayList<>(List.of(
                row(null, "TECH", "TECH", "开发"),
                row(10, null, "TECH", "开发"),
                row(10, "TECH", null, "开发"),
                row(10, "TECH", "TECH", null),
                row(10, "TECH", "TECH", "  ")));
        assertTrue(CareerMarketService.toRules(rows).isEmpty());
        assertTrue(CareerMarketService.toRules(null).isEmpty());
    }

    private static DirectionRuleRow row(Integer priority, String direction, String family,
            String keyword) {
        DirectionRuleRow row = new DirectionRuleRow();
        row.priority = priority;
        row.directionCode = direction;
        row.familyCode = family;
        row.keyword = keyword;
        return row;
    }
}
