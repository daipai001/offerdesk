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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * 岗位族映射：把用户输入的「后端 / 数据 / 产品」等自由文本归一到系统枚举。
 *
 * <p>两层来源：
 * <ol>
 *   <li>管理端发布的 job_family_rules：family 必须能归一到上述枚举（枚举码或其中文名），
 *       keywords 作为该族的别名。数据库规则优先，可覆盖内置别名；</li>
 *   <li>内置别名表 {@link JobFamilyCatalog}（{@code resources/data/job-family-aliases.json}），
 *       数组顺序即优先级，作为兜底保证规则表为空时行为不变。</li>
 * </ol>
 *
 * 规则表按 30 秒 TTL 缓存，发布规则后最多半分钟生效，避免每次匹配都查库。
 */
@Component
public class JobFamilySupport {

    private static final Logger log = LoggerFactory.getLogger(JobFamilySupport.class);
    private static final long CACHE_TTL_MILLIS = 30_000L;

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
        JobFamilyCatalog.Family definition = JobFamilyCatalog.byCode(family);
        return definition == null ? "其他" : definition.name();
    }

    /** 自由文本转岗位族枚举；无法识别时返回 null。数据库规则优先，内置别名兜底。 */
    public String resolve(String target) {
        if (target == null || target.isBlank()) {
            return null;
        }
        String value = target.trim().toLowerCase(Locale.ROOT);
        String rule = resolveRule(value);
        if (rule != null) {
            return rule;
        }
        return JobFamilyCatalog.resolve(value);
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

    /** 数据库规则取最长命中；同长度按关键字字典序，结果与 DB 返回顺序无关。 */
    private String resolveRule(String value) {
        String bestKeyword = null;
        String bestFamily = null;
        for (Map.Entry<String, String> entry : currentRuleAliases().entrySet()) {
            String keyword = entry.getKey();
            if (!value.contains(keyword)) {
                continue;
            }
            if (bestKeyword == null
                    || keyword.length() > bestKeyword.length()
                    || (keyword.length() == bestKeyword.length()
                    && keyword.compareTo(bestKeyword) < 0)) {
                bestKeyword = keyword;
                bestFamily = entry.getValue();
            }
        }
        return bestFamily;
    }

    /** 把规则表的族名归一到枚举；归不到的行会被忽略（family 建议用六类族名或其中文名）。 */
    private static String codeOfFamily(String family) {
        if (family == null || family.isBlank()) {
            return null;
        }
        String trimmed = family.trim();
        JobFamilyCatalog.Family exact = JobFamilyCatalog.byCode(trimmed.toUpperCase(Locale.ROOT));
        if (exact != null) {
            return exact.code();
        }
        return JobFamilyCatalog.resolve(trimmed.toLowerCase(Locale.ROOT));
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
            List<JobFamilyRuleEntity> active = jobFamilyRuleMapper.listActive();
            Map<String, String> loaded = new LinkedHashMap<>();
            if (active == null) {
                return loaded;
            }
            for (JobFamilyRuleEntity rule : active) {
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
