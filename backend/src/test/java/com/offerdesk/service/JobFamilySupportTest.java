package com.offerdesk.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class JobFamilySupportTest {

    private final JobFamilySupport support = new JobFamilySupport();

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
}
