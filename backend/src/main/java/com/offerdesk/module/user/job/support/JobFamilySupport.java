package com.offerdesk.module.user.job.support;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.offerdesk.module.user.job.domain.entity.JobFamilyRuleEntity;
import com.offerdesk.module.user.job.mapper.JobFamilyRuleMapper;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * 岗位族映射：把用户输入的「后端 / 数据 / 产品」等自由文本归一到系统枚举。
 *
 * <p>两层来源：
 * <ol>
 *   <li>代码内置的六类别名表（TECH/DATA/PRODUCT/DESIGN/OPERATION/SALES/OTHER），保证规则表为空时行为不变；</li>
 *   <li>管理端发布的 job_family_rules：family 必须能归一到上述枚举（枚举码或其中文名），
 *       keywords 作为该族的额外别名。family 无法归一的行会被忽略，不影响匹配。</li>
 * </ol>
 * 规则表按 30 秒 TTL 缓存，发布规则后最多半分钟生效，避免每次匹配都查库。
 */
@Component
public class JobFamilySupport {

    private static final Logger log = LoggerFactory.getLogger(JobFamilySupport.class);
    private static final long CACHE_TTL_MILLIS = 30_000L;

    private static final Map<String, List<String>> ALIASES = Map.of(
            "TECH", List.of("技术", "研发", "开发", "后端", "前端", "全栈", "测试", "运维",
                    "客户端", "安卓", "android", "ios", "架构"),
            "DATA", List.of("数据", "数据分析", "数据开发", "算法", "机器学习", "ai"),
            "PRODUCT", List.of("产品", "产品经理"),
            "DESIGN", List.of("设计", "ui", "ux", "交互", "视觉"),
            "OPERATION", List.of("运营", "用户运营", "内容运营"),
            "SALES", List.of("销售", "市场", "商务", "客户"),
            "OTHER", List.of("其他"));

    private final JobFamilyRuleMapper jobFamilyRuleMapper;
    private final ObjectMapper objectMapper;

    private volatile Map<String, String> ruleAliases = Map.of();
    private volatile long cacheLoadedAt = 0L;

    public JobFamilySupport(JobFamilyRuleMapper jobFamilyRuleMapper, ObjectMapper objectMapper) {
        this.jobFamilyRuleMapper = jobFamilyRuleMapper;
        this.objectMapper = objectMapper;
    }

    /** 枚举转中文名。 */
    public String textOf(String family) {
        if (family == null) {
            return "其他";
        }
        return switch (family) {
            case "TECH" -> "技术";
            case "DATA" -> "数据";
            case "PRODUCT" -> "产品";
            case "DESIGN" -> "设计";
            case "OPERATION" -> "运营";
            case "SALES" -> "销售/市场";
            default -> "其他";
        };
    }

    /** 自由文本转岗位族枚举；无法识别时返回 null。内置别名优先，其次查规则表。 */
    public String resolve(String target) {
        if (target == null || target.isBlank()) {
            return null;
        }
        String value = target.trim().toLowerCase(Locale.ROOT);
        String builtIn = resolveBuiltIn(value);
        if (builtIn != null) {
            return builtIn;
        }
        for (Map.Entry<String, String> entry : currentRuleAliases().entrySet()) {
            if (value.contains(entry.getKey())) {
                return entry.getValue();
            }
        }
        return null;
    }

    /** 岗位族是否命中任一目标（支持自由文本）。 */
    public boolean matches(String jobFamily, List<String> targets) {
        if (jobFamily == null || targets == null || targets.isEmpty()) {
            return false;
        }
        for (String target : targets) {
            String code = resolve(target);
            if (code != null && code.equals(jobFamily)) {
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------

    private static String resolveBuiltIn(String value) {
        for (Map.Entry<String, List<String>> entry : ALIASES.entrySet()) {
            if (entry.getKey().equalsIgnoreCase(value)) {
                return entry.getKey();
            }
            for (String alias : entry.getValue()) {
                if (value.contains(alias)) {
                    return entry.getKey();
                }
            }
        }
        return null;
    }

    /** 把规则表的族名归一到枚举；归不到的行会被忽略（family 建议用六类族名或其中文名）。 */
    private static String codeOfFamily(String family) {
        if (family == null || family.isBlank()) {
            return null;
        }
        String trimmed = family.trim();
        String upper = trimmed.toUpperCase(Locale.ROOT);
        if (ALIASES.containsKey(upper)) {
            return upper;
        }
        return resolveBuiltIn(trimmed.toLowerCase(Locale.ROOT));
    }

    private Map<String, String> currentRuleAliases() {
        long now = System.currentTimeMillis();
        Map<String, String> cached = ruleAliases;
        if (now - cacheLoadedAt < CACHE_TTL_MILLIS) {
            return cached;
        }
        synchronized (this) {
            if (now - cacheLoadedAt < CACHE_TTL_MILLIS) {
                return ruleAliases;
            }
            ruleAliases = loadRuleAliases();
            cacheLoadedAt = now;
            return ruleAliases;
        }
    }

    private Map<String, String> loadRuleAliases() {
        try {
            Map<String, String> loaded = new LinkedHashMap<>();
            for (JobFamilyRuleEntity rule : jobFamilyRuleMapper.listActive()) {
                String code = codeOfFamily(rule.family);
                if (code == null) {
                    log.warn("job family rule ignored, family cannot map to enum: {}", rule.family);
                    continue;
                }
                for (String keyword : parseKeywords(rule.keywords)) {
                    String alias = keyword.trim().toLowerCase(Locale.ROOT);
                    if (!alias.isEmpty()) {
                        loaded.putIfAbsent(alias, code);
                    }
                }
            }
            return Collections.unmodifiableMap(loaded);
        } catch (RuntimeException ex) {
            // 读表失败时退回内置别名表，不阻断匹配
            log.warn("read job family rules failed, fallback to built-in aliases: {}", ex.getMessage());
            return Map.of();
        }
    }

    private List<String> parseKeywords(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<List<String>>() {
            });
        } catch (JsonProcessingException ex) {
            log.warn("parse job family keywords failed: {}", ex.getOriginalMessage());
            return List.of();
        }
    }
}
