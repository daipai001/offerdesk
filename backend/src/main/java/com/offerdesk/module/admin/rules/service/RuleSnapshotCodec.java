package com.offerdesk.module.admin.rules.service;

import com.offerdesk.common.api.BizException;
import com.offerdesk.common.api.ErrorCode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import com.offerdesk.module.user.resume.mapper.ResumeMapper;

/**
 * 规则快照 schema v2 的解析、校验与 diff 展示。
 *
 * <p>正式结构见 docs/planned/spec/rule-snapshot-and-admin-write.md §A：
 * <pre>
 * { "schema_version": 2, "rules": [ { ... }, { ... } ] }
 * </pre>
 * JOB_FAMILY 条目为 {family, parent, keywords[], enabled}，
 * SKILL_ALIAS 条目为 {alias, canonical, enabled}。
 *
 * <p>两条硬约束：
 * <ol>
 *   <li>normalized_alias 只做 trim + 小写（Locale.ROOT），与用户端
 *       ResumeMapper.findCanonicalSkill 的查找口径完全一致；</li>
 *   <li>校验失败一律 400，错误信息带「第 N 条规则」，便于运营直接定位。</li>
 * </ol>
 */
public final class RuleSnapshotCodec {

    public static final int SCHEMA_VERSION = 2;
    private static final int MAX_RULES = 2000;
    private static final int MAX_FAMILY_LENGTH = 32;
    private static final int MAX_KEYWORDS = 50;
    private static final int MAX_ALIAS_LENGTH = 64;
    private static final String SPEC_HINT = "（结构见 docs/planned/spec/rule-snapshot-and-admin-write.md §A）";

    private RuleSnapshotCodec() {
    }

    /** 岗位族规则条目。 */
    public record JobFamilyRule(String family, String parent, List<String> keywords, boolean enabled) {
    }

    /** 技能别名条目；normalizedAlias 由服务端计算，用于唯一性与 diff 键。 */
    public record SkillAliasRule(String alias, String canonical, String normalizedAlias, boolean enabled) {
    }

    // ------------------------------------------------------------------
    // 解析
    // ------------------------------------------------------------------

    public static List<JobFamilyRule> jobFamilies(Map<String, Object> snapshot) {
        List<Map<String, Object>> raws = rawRules(snapshot);
        List<JobFamilyRule> rules = new ArrayList<>(raws.size());
        Set<String> families = new LinkedHashSet<>();
        for (int i = 0; i < raws.size(); i++) {
            Map<String, Object> raw = raws.get(i);
            String where = "第 " + (i + 1) + " 条规则";
            String family = text(raw.get("family"), where + "：family", MAX_FAMILY_LENGTH, true);
            if (!families.add(family)) {
                throw invalid(where + "：family 重复（" + family + "）");
            }
            String parent = text(raw.get("parent"), where + "：parent", MAX_FAMILY_LENGTH, false);
            rules.add(new JobFamilyRule(family, parent, keywords(raw.get("keywords"), where),
                    bool(raw.get("enabled"), where)));
        }
        // parent 必须指向同一快照里的 family，避免发布后出现悬空父子关系
        for (int i = 0; i < rules.size(); i++) {
            JobFamilyRule rule = rules.get(i);
            if (rule.parent() != null && !families.contains(rule.parent())) {
                throw invalid("第 " + (i + 1) + " 条规则：parent（" + rule.parent()
                        + "）不在本快照的 family 列表中");
            }
        }
        return rules;
    }

    public static List<SkillAliasRule> skillAliases(Map<String, Object> snapshot) {
        List<Map<String, Object>> raws = rawRules(snapshot);
        List<SkillAliasRule> rules = new ArrayList<>(raws.size());
        Set<String> normalizedAliases = new LinkedHashSet<>();
        for (int i = 0; i < raws.size(); i++) {
            Map<String, Object> raw = raws.get(i);
            String where = "第 " + (i + 1) + " 条规则";
            String alias = text(raw.get("alias"), where + "：alias", MAX_ALIAS_LENGTH, true);
            String canonical = text(raw.get("canonical"), where + "：canonical", MAX_ALIAS_LENGTH, true);
            String normalized = normalizeAlias(alias);
            if (normalized.length() > MAX_ALIAS_LENGTH) {
                throw invalid(where + "：alias 归一后超过 " + MAX_ALIAS_LENGTH + " 字");
            }
            if (!normalizedAliases.add(normalized)) {
                throw invalid(where + "：alias 归一后与前面的条目重复（" + normalized + "）");
            }
            rules.add(new SkillAliasRule(alias, canonical, normalized,
                    bool(raw.get("enabled"), where)));
        }
        return rules;
    }

    /** 与用户端一致的归一方式：只 trim + 小写，不做标点/全角折叠。 */
    public static String normalizeAlias(String alias) {
        return alias.trim().toLowerCase(Locale.ROOT);
    }

    // ------------------------------------------------------------------
    // 序列化（把校验后的规则写成规范化快照，发布时按它物化）
    // ------------------------------------------------------------------

    public static Map<String, Object> envelope(List<Map<String, Object>> rules) {
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("schema_version", SCHEMA_VERSION);
        snapshot.put("rules", rules);
        return snapshot;
    }

    public static Map<String, Object> toMap(JobFamilyRule rule) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("family", rule.family());
        item.put("parent", rule.parent());
        item.put("keywords", rule.keywords());
        item.put("enabled", rule.enabled());
        return item;
    }

    public static Map<String, Object> toMap(SkillAliasRule rule) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("alias", rule.alias());
        item.put("canonical", rule.canonical());
        item.put("enabled", rule.enabled());
        return item;
    }

    // ------------------------------------------------------------------
    // diff 展示
    // ------------------------------------------------------------------

    /** 新增 / 移除时的展示文本：岗位族用 family，技能别名用 alias→canonical。 */
    public static String display(JobFamilyRule rule) {
        return rule.family();
    }

    public static String display(SkillAliasRule rule) {
        return rule.alias() + "→" + rule.canonical();
    }

    /** 同键条目内容是否完全一致（keywords 先排序再比）。 */
    public static boolean same(JobFamilyRule before, JobFamilyRule after) {
        return before.family().equals(after.family())
                && Objects.equals(before.parent(), after.parent())
                && sorted(before.keywords()).equals(sorted(after.keywords()))
                && before.enabled() == after.enabled();
    }

    public static boolean same(SkillAliasRule before, SkillAliasRule after) {
        return before.canonical().equals(after.canonical()) && before.enabled() == after.enabled();
    }

    /**
     * 同键但内容变化时的展示文本，例如：
     * <ul>
     *   <li>{@code 互联网（keywords: 前端,小程序 → 前端,Vue）}</li>
     *   <li>{@code JS（JavaScript → ECMAScript）}</li>
     * </ul>
     */
    public static String change(JobFamilyRule name, JobFamilyRule before, JobFamilyRule after) {
        Map<String, String> beforeAspects = new LinkedHashMap<>();
        beforeAspects.put("keywords", keywordsText(before.keywords()));
        beforeAspects.put("parent", before.parent() == null ? "（无）" : before.parent());
        beforeAspects.put("enabled", before.enabled() ? "启用" : "停用");
        Map<String, String> afterAspects = new LinkedHashMap<>();
        afterAspects.put("keywords", keywordsText(after.keywords()));
        afterAspects.put("parent", after.parent() == null ? "（无）" : after.parent());
        afterAspects.put("enabled", after.enabled() ? "启用" : "停用");
        return changeText(name.family(), beforeAspects, afterAspects);
    }

    public static String change(SkillAliasRule name, SkillAliasRule before, SkillAliasRule after) {
        Map<String, String> beforeAspects = new LinkedHashMap<>();
        // 空标签表示省略字段名，直接展示「旧 → 新」
        beforeAspects.put("", before.canonical());
        beforeAspects.put("enabled", before.enabled() ? "启用" : "停用");
        Map<String, String> afterAspects = new LinkedHashMap<>();
        afterAspects.put("", after.canonical());
        afterAspects.put("enabled", after.enabled() ? "启用" : "停用");
        return changeText(name.alias(), beforeAspects, afterAspects);
    }

    private static String changeText(String name, Map<String, String> before, Map<String, String> after) {
        List<String> parts = new ArrayList<>();
        for (Map.Entry<String, String> entry : after.entrySet()) {
            String oldValue = before.get(entry.getKey());
            if (oldValue == null || oldValue.equals(entry.getValue())) {
                continue;
            }
            parts.add(entry.getKey().isEmpty()
                    ? oldValue + " → " + entry.getValue()
                    : entry.getKey() + ": " + oldValue + " → " + entry.getValue());
        }
        return name + "（" + String.join("；", parts) + "）";
    }

    /** keywords 先排序再比较，忽略条目内顺序差异。 */
    private static String keywordsText(List<String> keywords) {
        return keywords.isEmpty() ? "（无）" : String.join(",", sorted(keywords));
    }

    private static List<String> sorted(List<String> keywords) {
        List<String> copy = new ArrayList<>(keywords);
        copy.sort(String::compareTo);
        return copy;
    }

    // ------------------------------------------------------------------
    // 基础校验
    // ------------------------------------------------------------------

    private static List<Map<String, Object>> rawRules(Map<String, Object> snapshot) {
        if (snapshot == null) {
            throw invalid("snapshot 不能为空" + SPEC_HINT);
        }
        Object schemaVersion = snapshot.get("schema_version");
        if (schemaVersion != null) {
            int version = schemaVersion instanceof Number number ? number.intValue() : -1;
            if (version != SCHEMA_VERSION) {
                throw invalid("snapshot.schema_version 只支持 " + SCHEMA_VERSION + SPEC_HINT);
            }
        }
        Object rules = snapshot.get("rules");
        if (!(rules instanceof List<?> list)) {
            throw invalid("snapshot.rules 必须是数组" + SPEC_HINT);
        }
        if (list.size() > MAX_RULES) {
            throw invalid("规则最多 " + MAX_RULES + " 条");
        }
        List<Map<String, Object>> raws = new ArrayList<>(list.size());
        for (int i = 0; i < list.size(); i++) {
            if (!(list.get(i) instanceof Map<?, ?> map)) {
                throw invalid("第 " + (i + 1) + " 条规则必须是对象，而不是字符串" + SPEC_HINT);
            }
            Map<String, Object> raw = new LinkedHashMap<>();
            map.forEach((key, value) -> raw.put(String.valueOf(key), value));
            raws.add(raw);
        }
        return raws;
    }

    private static String text(Object value, String label, int maxLength, boolean required) {
        if (value == null) {
            if (required) {
                throw invalid(label + " 必填");
            }
            return null;
        }
        if (!(value instanceof String string)) {
            throw invalid(label + " 必须是字符串");
        }
        String trimmed = string.trim();
        if (trimmed.isEmpty()) {
            if (required) {
                throw invalid(label + " 必填");
            }
            return null;
        }
        if (trimmed.length() > maxLength) {
            throw invalid(label + " 最长 " + maxLength + " 字");
        }
        return trimmed;
    }

    private static List<String> keywords(Object value, String where) {
        if (value == null) {
            return List.of();
        }
        if (!(value instanceof List<?> list)) {
            throw invalid(where + "：keywords 必须是字符串数组");
        }
        if (list.size() > MAX_KEYWORDS) {
            throw invalid(where + "：keywords 最多 " + MAX_KEYWORDS + " 个");
        }
        Set<String> unique = new LinkedHashSet<>();
        for (Object item : list) {
            unique.add(text(item, where + "：keywords 元素", MAX_FAMILY_LENGTH, true));
        }
        return List.copyOf(unique);
    }

    private static boolean bool(Object value, String where) {
        if (value == null) {
            return true;
        }
        if (!(value instanceof Boolean bool)) {
            throw invalid(where + "：enabled 必须是布尔值");
        }
        return bool;
    }

    private static BizException invalid(String message) {
        return new BizException(ErrorCode.INVALID_PARAM, message);
    }
}
