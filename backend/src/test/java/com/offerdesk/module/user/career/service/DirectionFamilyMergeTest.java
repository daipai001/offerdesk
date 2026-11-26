package com.offerdesk.module.user.career.service;

import com.offerdesk.module.user.career.domain.entity.DirectionParentRow;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class DirectionFamilyMergeTest {

    private static DirectionParentRow row(String code, String parentCode) {
        DirectionParentRow row = new DirectionParentRow();
        row.code = code;
        row.parentCode = parentCode;
        return row;
    }

    @Test
    void keepsBuiltInMappingsWhenDatabaseIsEmpty() {
        Map<String, String> merged = CareerMarketService.mergeDirectionFamily(List.of());
        // 技术方向在库里 parent_code 为 NULL，必须继续沿用内置映射
        assertEquals("TECH", merged.get("BACKEND"));
        assertEquals("TECH", merged.get("DATA_ANALYST"));
        assertEquals("PRODUCT_DESIGN", merged.get("PRODUCT"));
        assertEquals("OTHER", merged.get("GENERAL"));
    }

    @Test
    void databaseOverridesBuiltIn() {
        Map<String, String> merged = CareerMarketService.mergeDirectionFamily(
                List.of(row("BACKEND", "ENGINEERING"), row("NEW_DIRECTION", "OPERATIONS")));
        assertEquals("ENGINEERING", merged.get("BACKEND"));
        assertEquals("OPERATIONS", merged.get("NEW_DIRECTION"));
    }

    @Test
    void ignoresNullAndBlankParents() {
        Map<String, String> merged = CareerMarketService.mergeDirectionFamily(
                List.of(row("BACKEND", null), row("FRONTEND", "  "), row(null, "TECH")));
        // 空父级不能把内置映射冲掉
        assertEquals("TECH", merged.get("BACKEND"));
        assertEquals("TECH", merged.get("FRONTEND"));
        assertEquals(21, merged.size());
    }

    @Test
    void handlesNullRows() {
        Map<String, String> merged = CareerMarketService.mergeDirectionFamily(null);
        assertEquals("TECH", merged.get("BACKEND"));
        assertEquals(21, merged.size());
    }

    @Test
    void resultIsImmutable() {
        Map<String, String> merged = CareerMarketService.mergeDirectionFamily(List.of());
        assertThrows(UnsupportedOperationException.class, () -> merged.put("X", "Y"));
    }
}
