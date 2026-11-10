package com.offerdesk.module.admin.rules.service;

import com.offerdesk.common.api.BizException;
import com.offerdesk.common.api.ErrorCode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 规则快照 schema v2 校验：字段约束、去重口径与 diff 展示文本。
 *
 * <p>这些规则直接决定发布后写进规则表的内容，所以按「拒绝什么」逐条覆盖。
 */
class RuleSnapshotCodecTest {

    @Test
    void parsesJobFamilyWithDefaults() {
        List<RuleSnapshotCodec.JobFamilyRule> rules = RuleSnapshotCodec.jobFamilies(
                snapshot(rule("family", "TECH")));
        assertEquals(1, rules.size());
        RuleSnapshotCodec.JobFamilyRule rule = rules.get(0);
        assertEquals("TECH", rule.family());
        assertNull(rule.parent());
        assertEquals(List.of(), rule.keywords());
        assertTrue(rule.enabled());
    }

    @Test
    void trimsFamilyAndKeepsKeywordOrderWithoutDuplicate() {
        Map<String, Object> raw = rule("family", "  技术  ");
        raw.put("keywords", List.of(" Java ", "java", "Java"));
        List<RuleSnapshotCodec.JobFamilyRule> rules = RuleSnapshotCodec.jobFamilies(snapshot(raw));
        assertEquals("技术", rules.get(0).family());
        assertEquals(List.of("Java", "java"), rules.get(0).keywords());
    }

    @Test
    void rejectsStringRules() {
        assertEquals(ErrorCode.INVALID_PARAM, assertThrows(BizException.class,
                () -> RuleSnapshotCodec.jobFamilies(snapshotRaw(List.of("internet")))).errorCode());
    }

    @Test
    void rejectsUnsupportedSchemaVersion() {
        Map<String, Object> raw = new LinkedHashMap<>();
        raw.put("schema_version", 1);
        raw.put("rules", List.of(rule("family", "TECH")));
        assertEquals(ErrorCode.INVALID_PARAM,
                assertThrows(BizException.class, () -> RuleSnapshotCodec.jobFamilies(raw)).errorCode());
    }

    @Test
    void rejectsDuplicateFamily() {
        assertEquals(ErrorCode.INVALID_PARAM, assertThrows(BizException.class,
                () -> RuleSnapshotCodec.jobFamilies(snapshot(rule("family", "TECH"), rule("family", "TECH"))))
                .errorCode());
    }

    @Test
    void rejectsDanglingParent() {
        Map<String, Object> child = rule("family", "小程序");
        child.put("parent", "互联网");
        assertEquals(ErrorCode.INVALID_PARAM, assertThrows(BizException.class,
                () -> RuleSnapshotCodec.jobFamilies(snapshot(child))).errorCode());
    }

    @Test
    void skillAliasNormalizesAndRejectsDuplicates() {
        Map<String, Object> alias = new LinkedHashMap<>();
        alias.put("alias", "  JS ");
        alias.put("canonical", "JavaScript");
        List<RuleSnapshotCodec.SkillAliasRule> rules = RuleSnapshotCodec.skillAliases(snapshot(alias));
        assertEquals("js", rules.get(0).normalizedAlias());
        assertEquals("JS", rules.get(0).alias());

        Map<String, Object> second = new LinkedHashMap<>();
        second.put("alias", "js");
        second.put("canonical", "ECMAScript");
        assertEquals(ErrorCode.INVALID_PARAM, assertThrows(BizException.class,
                () -> RuleSnapshotCodec.skillAliases(snapshot(alias, second))).errorCode());
    }

    @Test
    void keywordChangeTextNamesBothSides() {
        Map<String, Object> before = rule("family", "互联网");
        before.put("keywords", List.of("前端", "小程序"));
        Map<String, Object> after = rule("family", "互联网");
        after.put("keywords", List.of("前端", "Vue"));
        RuleSnapshotCodec.JobFamilyRule beforeRule = RuleSnapshotCodec.jobFamilies(snapshot(before)).get(0);
        RuleSnapshotCodec.JobFamilyRule afterRule = RuleSnapshotCodec.jobFamilies(snapshot(after)).get(0);

        String text = RuleSnapshotCodec.change(afterRule, beforeRule, afterRule);
        assertTrue(text.startsWith("互联网"));
        assertTrue(text.contains("keywords"));
        assertTrue(text.contains("→"));
    }

    // ------------------------------------------------------------------

    private static Map<String, Object> snapshot(Map<String, Object>... rules) {
        return snapshotRaw(List.of(rules));
    }

    private static Map<String, Object> snapshotRaw(List<?> rules) {
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("schema_version", 2);
        snapshot.put("rules", rules);
        return snapshot;
    }

    private static Map<String, Object> rule(String key, String value) {
        Map<String, Object> rule = new LinkedHashMap<>();
        rule.put(key, value);
        return rule;
    }
}
