package com.offerdesk.module.user.career.service;

import com.offerdesk.module.user.capability.domain.entity.CapabilityAliasEntity;
import com.offerdesk.module.user.capability.domain.entity.CapabilityEntity;
import com.offerdesk.module.user.career.domain.entity.CareerTitleClusterEntity;
import com.offerdesk.module.user.job.domain.entity.JobEntity;
import com.offerdesk.module.user.career.domain.entity.DirectionParentRow;
import com.offerdesk.module.user.career.domain.entity.DirectionRuleRow;
import com.offerdesk.module.user.career.domain.entity.JobMarketSampleRow;
import com.offerdesk.module.user.job.domain.entity.RequirementEntity;
import com.offerdesk.module.user.career.mapper.CareerMarketMapper;
import com.offerdesk.module.user.career.support.DirectionRuleCatalog;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 公共岗位能力库的写入与回填。
 *
 * <p>输入是已完成解析的用户岗位，输出只保留去标识化样本：岗位标题、公司、城市、
 * 薪资、职业大类/方向与归一化能力。公共表不保存 user_id、岗位 ID 或原始 JD。
 *
 * <p>去重键优先使用 jobs.dedupe_hash；同一份 JD 无论被多少用户导入，只会形成
 * 一条 job_market_samples。没有 dedupe_hash 的旧数据用公司 + 标题 + 城市兜底。
 */
@Service
public class CareerMarketService {

    private static final Logger log = LoggerFactory.getLogger(CareerMarketService.class);
    private static final int MAX_TITLE_LENGTH = 200;
    private static final int MAX_CLUSTER_KEY_LENGTH = 320;
    private static final Set<String> FAMILY_CODES = Set.of(
            "TECH", "PRODUCT_DESIGN", "OPERATIONS", "MARKETING_SALES", "CORPORATE",
            "SUPPLY_CHAIN", "EDUCATION_HEALTH", "FINANCE", "OTHER");
    /**
     * 方向 → 所属大类的内置兜底。运行时优先读 career_directions.parent_code，
     * 读不到（技术方向的 parent_code 为空）或读表失败时，回退到这张表。
     */
    private static final Map<String, String> DIRECTION_FAMILY = Map.ofEntries(
            Map.entry("BACKEND", "TECH"),
            Map.entry("FULLSTACK", "TECH"),
            Map.entry("FRONTEND", "TECH"),
            Map.entry("AI_APP", "TECH"),
            Map.entry("DATA_ENGINEER", "TECH"),
            Map.entry("DATA_ANALYST", "TECH"),
            Map.entry("TEST_DEV", "TECH"),
            Map.entry("PRODUCT", "PRODUCT_DESIGN"),
            Map.entry("DESIGN", "PRODUCT_DESIGN"),
            Map.entry("OPERATION", "OPERATIONS"),
            Map.entry("MARKETING", "MARKETING_SALES"),
            Map.entry("SALES", "MARKETING_SALES"),
            Map.entry("HR", "CORPORATE"),
            Map.entry("LEGAL_ADMIN", "CORPORATE"),
            Map.entry("PROCUREMENT", "SUPPLY_CHAIN"),
            Map.entry("QUALITY_MFG", "SUPPLY_CHAIN"),
            Map.entry("TEACHING", "EDUCATION_HEALTH"),
            Map.entry("HEALTHCARE", "EDUCATION_HEALTH"),
            Map.entry("FINANCE_ANALYSIS", "FINANCE"),
            Map.entry("RISK", "FINANCE"),
            Map.entry("GENERAL", "OTHER"));

    private static final List<String> SENIORITY_TOKENS = List.of(
            "高级", "资深", "初级", "中级", "校招", "社招", "急聘", "急招",
            "兼职", "全职", "远程", "长期", "短期");

    private final CareerMarketMapper careerMarketMapper;
    private final TransactionTemplate transactionTemplate;

    /** 方向父级映射缓存：与 JobFamilySupport 一致，30 秒过期，读失败不影响主流程。 */
    private static final long DIRECTION_CACHE_TTL_MILLIS = 30_000L;
    private volatile Map<String, String> directionFamily = DIRECTION_FAMILY;
    private volatile long directionFamilyLoadedAt = 0L;
    private volatile List<DirectionRuleCatalog.Rule> directionRules = DirectionRuleCatalog.rules();
    private volatile long directionRulesLoadedAt = 0L;

    public CareerMarketService(CareerMarketMapper careerMarketMapper,
            PlatformTransactionManager transactionManager) {
        this.careerMarketMapper = careerMarketMapper;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    /**
     * 岗位解析完成后写入公共库。调用方负责吞掉异常，公共库失败不能影响私人岗位解析。
     */
    public IngestResult ingestParsedJob(long jobId) {
        IngestResult result = transactionTemplate.execute(status -> ingest(jobId));
        return result == null ? IngestResult.skipped(jobId) : result;
    }

    /**
     * 回填所有已解析岗位。单个岗位失败不影响其他岗位，返回实际写入与失败数量。
     */
    public RebuildResult rebuildAll() {
        return rebuildAll(null);
    }

    /**
     * 带进度回调的全量回填；progress 每处理完一个岗位回调一次已处理数量。
     * 供管理端异步重建任务使用，避免长请求超时。
     */
    public RebuildResult rebuildAll(java.util.function.IntConsumer progress) {
        List<JobEntity> jobs = careerMarketMapper.listParsedJobs();
        int ingested = 0;
        int skipped = 0;
        int failed = 0;
        for (int index = 0; index < jobs.size(); index++) {
            JobEntity job = jobs.get(index);
            try {
                IngestResult result = ingestParsedJob(job.id);
                if (result.ingested()) {
                    ingested++;
                } else {
                    skipped++;
                }
            } catch (RuntimeException ex) {
                failed++;
                log.warn("career market ingest failed, job_id={}: {}", job.id, ex.getMessage());
            }
            if (progress != null) {
                progress.accept(index + 1);
            }
        }
        // 全量回填时同步清理没有源岗位的公共样本和没有样本的旧标题簇，并重算所有簇的统计。
        cleanupOrphanSamples();
        for (Long clusterId : careerMarketMapper.listClusterIds()) {
            refreshCluster(clusterId);
        }
        return new RebuildResult(jobs.size(), ingested, skipped, failed,
                careerMarketMapper.countClusters(), careerMarketMapper.countAllActiveSamples());
    }

    /** 岗位删除后移除对应的公共市场样本；同源 JD 仍被其他岗位引用时由 orphan 清理兜底。 */
    public void removeJobSample(String dedupeHash) {
        if (blank(dedupeHash)) {
            return;
        }
        String hash = dedupeHash.trim();
        if (careerMarketMapper.countActiveJobsByDedupeHash(hash) > 0) {
            return;
        }
        Long clusterId = careerMarketMapper.findSampleClusterId(hash);
        Long sampleId = careerMarketMapper.findSampleId(hash);
        if (clusterId == null || sampleId == null) {
            return;
        }
        careerMarketMapper.deleteSampleCapabilities(sampleId);
        careerMarketMapper.deleteSampleBySourceHash(hash);
        refreshCluster(clusterId);
    }

    /** 清理源岗位已删除的公共样本；供注销清理和全量重建复用。 */
    public void cleanupOrphanSamples() {
        if (careerMarketMapper.deleteOrphanSamples() > 0) {
            for (Long clusterId : careerMarketMapper.listClusterIds()) {
                refreshCluster(clusterId);
            }
        }
    }

    /** 供岗位选择器按标题归类，不写入公共库。 */
    public JobClassification classifyJob(String title, String jobFamily) {
        Classification classification = classify(title == null ? "" : title, jobFamily);
        return new JobClassification(classification.familyCode(), classification.directionCode(),
                classification.seniority());
    }

    /**
     * 逐条文本匹配能力别名，返回每条文本命中的能力 ID。
     * 用于简历能力画像：同一条目内的多个能力只计一次，跨条目再累计证据。
     */
    public List<Map<Long, Integer>> matchCapabilitiesPerText(List<String> texts) {
        if (texts == null || texts.isEmpty()) {
            return List.of();
        }
        List<AliasMatcher> matchers = buildMatchers();
        List<Map<Long, Integer>> result = new ArrayList<>(texts.size());
        for (String text : texts) {
            Map<Long, Integer> matched = new LinkedHashMap<>();
            if (text != null && !text.isBlank()) {
                String spaced = spacedText(text);
                String compact = compactText(text);
                for (AliasMatcher matcher : matchers) {
                    if (matcher.matches(spaced, compact)) {
                        matched.putIfAbsent(matcher.capabilityId(), 1);
                    }
                }
            }
            result.add(matched);
        }
        return result;
    }

    /** 能力字典 id → code/name，供匹配解释和报告快照使用。 */
    public Map<Long, CapabilityEntity> capabilityCatalog() {
        Map<Long, CapabilityEntity> result = new LinkedHashMap<>();
        for (CapabilityEntity capability : careerMarketMapper.listCapabilityCatalog()) {
            result.put(capability.id, capability);
        }
        return result;
    }

    /** 能力别名版本，写入匹配报告快照，便于回溯当时的字典。 */
    public String aliasVersion() {
        return careerMarketMapper.aliasVersion();
    }

    private IngestResult ingest(long jobId) {
        JobEntity job = careerMarketMapper.findParsedJob(jobId);
        if (job == null || blank(job.title)) {
            return IngestResult.skipped(jobId);
        }

        String title = truncate(job.title.trim(), MAX_TITLE_LENGTH);
        String normalizedTitle = normalizeTitle(title);
        if (normalizedTitle.isBlank()) {
            return IngestResult.skipped(jobId);
        }

        Classification classification = classify(title, job.jobFamily);
        String sourceHash = sourceHash(job, title);
        String clusterKey = truncate(classification.familyCode() + "|"
                + (classification.directionCode() == null ? "" : classification.directionCode())
                + "|" + normalizedTitle, MAX_CLUSTER_KEY_LENGTH);

        CareerTitleClusterEntity cluster = careerMarketMapper.findCluster(clusterKey);
        if (cluster == null) {
            CareerTitleClusterEntity created = new CareerTitleClusterEntity();
            created.familyCode = classification.familyCode();
            created.directionCode = classification.directionCode();
            created.clusterKey = clusterKey;
            created.canonicalTitle = title;
            created.sampleCount = 0;
            created.confidence = BigDecimal.ZERO;
            created.status = "ACTIVE";
            try {
                careerMarketMapper.insertCluster(created);
                cluster = created;
            } catch (DuplicateKeyException ex) {
                cluster = careerMarketMapper.findCluster(clusterKey);
                if (cluster == null) {
                    throw ex;
                }
            }
        }

        Long previousClusterId = careerMarketMapper.findSampleClusterId(sourceHash);
        JobMarketSampleRow sample = new JobMarketSampleRow();
        sample.clusterId = cluster.id;
        sample.sourceHash = sourceHash;
        sample.normalizedTitle = normalizedTitle;
        sample.company = truncateOrNull(job.company, 128);
        sample.city = truncateOrNull(job.city, 64);
        sample.salaryRange = truncateOrNull(job.salaryRange, 64);
        sample.familyCode = classification.familyCode();
        sample.directionCode = classification.directionCode();
        sample.seniority = classification.seniority();

        Long sampleId;
        if (previousClusterId == null) {
            try {
                careerMarketMapper.insertSample(sample);
                sampleId = sample.id;
            } catch (DuplicateKeyException ex) {
                // 并发导入同一份 JD：唯一键兜底，转成更新已有样本。
                careerMarketMapper.updateSample(sample);
                sampleId = careerMarketMapper.findSampleId(sourceHash);
            }
        } else {
            careerMarketMapper.updateSample(sample);
            sampleId = careerMarketMapper.findSampleId(sourceHash);
        }
        if (sampleId == null) {
            return IngestResult.skipped(jobId);
        }

        Map<Long, Integer> capabilities = extractCapabilities(
                careerMarketMapper.listRequirementsByJob(jobId));
        careerMarketMapper.deleteSampleCapabilities(sampleId);
        for (Map.Entry<Long, Integer> entry : capabilities.entrySet()) {
            careerMarketMapper.insertSampleCapability(sampleId, entry.getKey(), entry.getValue());
        }

        refreshCluster(cluster.id);
        if (previousClusterId != null && previousClusterId.longValue() != cluster.id.longValue()) {
            refreshCluster(previousClusterId);
        }
        return new IngestResult(jobId, cluster.id, sampleId, capabilities.size(), true);
    }

    /** 重新计算标题簇的能力频率、分层、样本量和置信度。 */
    private void refreshCluster(long clusterId) {
        refreshCluster(clusterId, true);
    }

    /** 管理端修正方向或排除样本后，只重算这个簇，不重新摄取岗位。 */
    public void refreshClusterStats(long clusterId) {
        refreshCluster(clusterId, false);
    }

    private void refreshCluster(long clusterId, boolean deleteIfEmpty) {
        int sampleCount = careerMarketMapper.countActiveSamples(clusterId);
        careerMarketMapper.deleteClusterCapabilities(clusterId);
        if (sampleCount == 0) {
            if (deleteIfEmpty) {
                careerMarketMapper.deleteEmptyCluster(clusterId);
            } else {
                careerMarketMapper.updateClusterSummary(clusterId, 0, BigDecimal.ZERO, null);
            }
            return;
        }
        careerMarketMapper.recomputeClusterCapabilities(clusterId);
        BigDecimal confidence = BigDecimal.valueOf(sampleCount / (sampleCount + 10.0))
                .setScale(4, RoundingMode.HALF_UP);
        LocalDateTime lastSeenAt = careerMarketMapper.latestSeenAt(clusterId);
        careerMarketMapper.updateClusterSummary(clusterId, sampleCount, confidence, lastSeenAt);
    }

    // ------------------------------------------------------------------
    // 能力抽取
    // ------------------------------------------------------------------

    private Map<Long, Integer> extractCapabilities(List<RequirementEntity> requirements) {
        if (requirements == null || requirements.isEmpty()) {
            return Map.of();
        }
        Map<Long, Integer> result = new LinkedHashMap<>();
        List<AliasMatcher> matchers = buildMatchers();
        for (RequirementEntity requirement : requirements) {
            if (requirement == null || blank(requirement.content)) {
                continue;
            }
            String spaced = spacedText(requirement.content);
            String compact = compactText(requirement.content);
            int importance = requirement.weight != null && requirement.weight >= 3 ? 3 : 1;
            List<Long> hits = new ArrayList<>();
            for (AliasMatcher matcher : matchers) {
                if (matcher.matches(spaced, compact)) {
                    hits.add(matcher.capabilityId());
                }
            }
            if (hits.size() > 1 && isAlternative(requirement.content)) {
                importance = 1;
            }
            for (Long capabilityId : hits) {
                result.merge(capabilityId, importance, Math::max);
            }
        }
        return result;
    }

    private static boolean isAlternative(String content) {
        if (content == null || content.isBlank()) {
            return false;
        }
        return content.contains("或") || content.contains("至少一门")
                || content.contains("至少一种") || content.contains("任选")
                || content.contains("之一");
    }

    private List<AliasMatcher> buildMatchers() {
        Map<String, Long> index = new HashMap<>();
        for (CapabilityAliasEntity alias : careerMarketMapper.listAliases()) {
            addAlias(index, alias.normalizedAlias, alias.capabilityId);
            addAlias(index, alias.name, alias.capabilityId);
        }
        for (CapabilityAliasEntity capability : careerMarketMapper.listCapabilities()) {
            addAlias(index, capability.normalizedAlias, capability.capabilityId);
            addAlias(index, capability.name, capability.capabilityId);
        }
        List<AliasMatcher> matchers = new ArrayList<>();
        for (Map.Entry<String, Long> entry : index.entrySet()) {
            AliasMatcher matcher = AliasMatcher.of(entry.getKey(), entry.getValue());
            if (matcher != null) {
                matchers.add(matcher);
            }
        }
        matchers.sort(Comparator.comparingInt(AliasMatcher::length).reversed());
        return matchers;
    }

    private void addAlias(Map<String, Long> index, String alias, Long capabilityId) {
        if (blank(alias) || capabilityId == null) {
            return;
        }
        String key = alias.trim().toLowerCase(Locale.ROOT);
        if (key.length() >= 2) {
            index.putIfAbsent(key, capabilityId);
        }
    }

    private record AliasMatcher(Long capabilityId, String compact, String spaced,
            Pattern asciiPattern, int length) {

        static AliasMatcher of(String alias, Long capabilityId) {
            String compact = compactText(alias);
            if (compact.isBlank()) {
                return null;
            }
            String spaced = spacedText(alias);
            boolean ascii = compact.matches("[a-z0-9+#.]+");
            if (ascii && compact.length() < 2) {
                return null;
            }
            Pattern pattern = null;
            if (ascii && !spaced.isBlank()) {
                pattern = Pattern.compile("(?<![a-z0-9+#.])"
                        + Pattern.quote(spaced) + "(?![a-z0-9+#.])");
            }
            return new AliasMatcher(capabilityId, compact, spaced, pattern, compact.length());
        }

        boolean matches(String spacedText, String compactText) {
            if (asciiPattern != null && asciiPattern.matcher(spacedText).find()) {
                return true;
            }
            if (compact.matches("[a-z0-9+#.]+")) {
                // 只有多词别名（如 spring boot）才允许在压缩文本中连写匹配；
                // 单词别名必须走边界匹配，避免 java 命中 javascript。
                return compact.length() >= 4 && spaced.contains(" ")
                        && compactText.contains(compact);
            }
            return compactText.contains(compact);
        }
    }

    // ------------------------------------------------------------------
    // 岗位标题归一与职业方向归类
    // ------------------------------------------------------------------

    public static String normalizeTitle(String title) {
        if (title == null) {
            return "";
        }
        String value = title.toLowerCase(Locale.ROOT);
        value = value.replaceAll("[（(\\[【][^）)\\]】]*[）)\\]】]", " ");
        value = value.replace("实习生", "实习");
        for (String token : SENIORITY_TOKENS) {
            value = value.replace(token, "");
        }
        value = value.replace("web前端", "前端");
        value = value.replaceAll("web\\s*前端", "前端");
        value = value.replace("服务端", "后端");
        value = value.replaceAll("[^\\p{IsHan}a-z0-9+#.]", "");
        return value;
    }

    private static String compactText(String value) {
        return value == null ? "" : value.toLowerCase(Locale.ROOT)
                .replaceAll("[^\\p{IsHan}a-z0-9+#.]", "");
    }

    private static String spacedText(String value) {
        return value == null ? "" : value.toLowerCase(Locale.ROOT)
                .replaceAll("[^\\p{IsHan}a-z0-9+#.]+", " ").trim();
    }

    private Classification classify(String title, String jobFamily) {
        String text = title.toLowerCase(Locale.ROOT);
        String family = normalizeFamily(jobFamily);
        boolean explicitOther = "OTHER".equals(family);
        String direction = null;

        // 规则来自 direction_rules 表（读不到时回退 data/direction-rules.json）：
        // 按 priority 升序匹配，命中第一条即停。加方向、调顺序只改数据，不用动 Java。
        for (DirectionRuleCatalog.Rule rule : currentRules()) {
            if (containsAny(text, rule.keywords())) {
                family = rule.family();
                direction = rule.direction();
                break;
            }
        }
        if (family == null) {
            family = "OTHER";
        }
        if (direction == null && "PRODUCT_DESIGN".equals(family) && text.contains("产品")) {
            direction = "PRODUCT";
        }
        if (direction == null && "OTHER".equals(family)
                && (explicitOther || text.contains("其他") || text.contains("综合"))) {
            direction = "GENERAL";
        }
        if (direction != null) {
            String mappedFamily = currentDirectionFamily().get(direction);
            if (mappedFamily != null) {
                family = mappedFamily;
            }
        }
        return new Classification(family, direction, seniority(title));
    }

    /**
     * 迁移期保留的旧实现，仅用于对比测试；确认与规则表一致后可删除。
     */
    @Deprecated
    Classification classifyLegacy(String title, String jobFamily) {
        String text = title.toLowerCase(Locale.ROOT);
        String family = normalizeFamily(jobFamily);
        boolean explicitOther = "OTHER".equals(family);
        String direction = null;

        // 标题关键词优先于旧 job_family，避免 "AI 产品经理" 被当成技术岗。
        if (text.contains("产品运营")) {
            family = "OPERATIONS";
            direction = "OPERATION";
        } else if (containsAny(text, "产品经理", "产品专员", "产品助理", "产品总监",
                "产品负责人", "product manager")) {
            family = "PRODUCT_DESIGN";
            direction = "PRODUCT";
        } else if (containsAny(text, "运营", "内容编辑", "新媒体", "用户增长", "社群")) {
            family = "OPERATIONS";
            direction = "OPERATION";
        } else if (containsAny(text, "设计师", "ui", "ux", "交互设计", "视觉设计",
                "平面设计", "工业设计", "用户研究")) {
            family = "PRODUCT_DESIGN";
            direction = "DESIGN";
        } else if (containsAny(text, "数据分析", "商业分析", "bi分析", "数据运营",
                "数据科学", "data analyst")) {
            family = "TECH";
            direction = "DATA_ANALYST";
        } else if (containsAny(text, "数据开发", "数据仓库", "数仓", "etl", "大数据开发",
                "数据平台", "data engineer")) {
            family = "TECH";
            direction = "DATA_ENGINEER";
        } else if (containsAny(text, "全栈", "full stack", "fullstack")) {
            family = "TECH";
            direction = "FULLSTACK";
        } else if (containsAny(text, "前端", "h5", "小程序", "react", "vue", "web开发")) {
            family = "TECH";
            direction = "FRONTEND";
        } else if (containsAny(text, "测试", "qa", "quality assurance")) {
            family = "TECH";
            direction = "TEST_DEV";
        } else if (containsAny(text, "算法", "人工智能", "大模型", "llm", "机器学习",
                "深度学习", "nlp", "计算机视觉", "ai开发", "ai工程师")) {
            family = "TECH";
            direction = "AI_APP";
        } else if (containsAny(text, "后端", "java", "服务端", "golang", "go开发", "python开发",
                "php", "c++", "c#", ".net", "node.js", "nodejs", "开发工程师")) {
            family = "TECH";
            direction = "BACKEND";
        } else if (containsAny(text, "销售", "客户经理", "商务拓展", "bd", "大客户",
                "渠道经理")) {
            family = "MARKETING_SALES";
            direction = "SALES";
        } else if (containsAny(text, "市场", "品牌", "营销", "推广", "投放", "公关")) {
            family = "MARKETING_SALES";
            direction = "MARKETING";
        } else if (containsAny(text, "人力资源", "hr", "招聘", "员工关系", "薪酬", "绩效")) {
            family = "CORPORATE";
            direction = "HR";
        } else if (containsAny(text, "行政", "法务", "合规", "秘书", "前台")) {
            family = "CORPORATE";
            direction = "LEGAL_ADMIN";
        } else if (containsAny(text, "风控", "风险", "信用")) {
            family = "FINANCE";
            direction = "RISK";
        } else if (containsAny(text, "财务", "会计", "审计", "税务", "出纳",
                "金融", "投资", "投研", "证券", "基金", "银行")) {
            family = "FINANCE";
            direction = "FINANCE_ANALYSIS";
        } else if (containsAny(text, "采购", "供应链", "物流", "仓储")) {
            family = "SUPPLY_CHAIN";
            direction = "PROCUREMENT";
        } else if (containsAny(text, "生产", "制造", "质量", "工艺", "设备", "厂务")) {
            family = "SUPPLY_CHAIN";
            direction = "QUALITY_MFG";
        } else if (containsAny(text, "教师", "讲师", "教学", "课程", "教研")) {
            family = "EDUCATION_HEALTH";
            direction = "TEACHING";
        } else if (containsAny(text, "医生", "护士", "临床", "护理", "健康管理")) {
            family = "EDUCATION_HEALTH";
            direction = "HEALTHCARE";
        }

        if (family == null) {
            family = "OTHER";
        }
        if (direction == null && "PRODUCT_DESIGN".equals(family) && text.contains("产品")) {
            direction = "PRODUCT";
        }
        if (direction == null && "OTHER".equals(family)
                && (explicitOther || text.contains("其他") || text.contains("综合"))) {
            direction = "GENERAL";
        }
        if (direction != null) {
            String mappedFamily = currentDirectionFamily().get(direction);
            if (mappedFamily != null) {
                family = mappedFamily;
            }
        }
        return new Classification(family, direction, seniority(title));
    }

    /**
     * 当前生效的方向 → 大类映射：数据库优先、内置表兜底，30 秒缓存。
     *
     * <p>技术方向在 career_directions 里 parent_code 为空，SQL 已过滤掉，
     * 它们继续使用内置映射，行为与改造前一致。
     */
    private Map<String, String> currentDirectionFamily() {
        long now = System.currentTimeMillis();
        Map<String, String> cached = directionFamily;
        if (now - directionFamilyLoadedAt < DIRECTION_CACHE_TTL_MILLIS) {
            return cached;
        }
        synchronized (this) {
            if (now - directionFamilyLoadedAt < DIRECTION_CACHE_TTL_MILLIS) {
                return directionFamily;
            }
            directionFamily = loadDirectionFamily();
            directionFamilyLoadedAt = now;
            return directionFamily;
        }
    }

    /**
     * 当前生效的分类规则：数据库优先、JSON 兜底，30 秒缓存。
     *
     * <p>表不存在、表为空或查询失败时使用 {@code data/direction-rules.json}，
     * 保证任何环境下分类都可用。
     */
    private List<DirectionRuleCatalog.Rule> currentRules() {
        long now = System.currentTimeMillis();
        List<DirectionRuleCatalog.Rule> cached = directionRules;
        if (now - directionRulesLoadedAt < DIRECTION_CACHE_TTL_MILLIS) {
            return cached;
        }
        synchronized (this) {
            if (now - directionRulesLoadedAt < DIRECTION_CACHE_TTL_MILLIS) {
                return directionRules;
            }
            directionRules = loadDirectionRules();
            directionRulesLoadedAt = now;
            return directionRules;
        }
    }

    private List<DirectionRuleCatalog.Rule> loadDirectionRules() {
        try {
            List<DirectionRuleCatalog.Rule> loaded =
                    toRules(careerMarketMapper.listDirectionRules());
            return loaded.isEmpty() ? DirectionRuleCatalog.rules() : loaded;
        } catch (RuntimeException ex) {
            log.warn("read direction_rules failed, fallback to json rules: {}", ex.getMessage());
            return DirectionRuleCatalog.rules();
        }
    }

    /** 把扁平的规则行按 priority 分组：同一 priority 共用 direction/family，关键词合并。 */
    static List<DirectionRuleCatalog.Rule> toRules(List<DirectionRuleRow> rows) {
        if (rows == null || rows.isEmpty()) {
            return List.of();
        }
        Map<Integer, String> directions = new LinkedHashMap<>();
        Map<Integer, String> families = new LinkedHashMap<>();
        Map<Integer, List<String>> keywords = new LinkedHashMap<>();
        for (DirectionRuleRow row : rows) {
            if (row == null || row.priority == null || blank(row.directionCode)
                    || blank(row.familyCode) || blank(row.keyword)) {
                continue;
            }
            directions.putIfAbsent(row.priority, row.directionCode.trim());
            families.putIfAbsent(row.priority, row.familyCode.trim());
            keywords.computeIfAbsent(row.priority, key -> new ArrayList<>()).add(row.keyword.trim());
        }
        List<DirectionRuleCatalog.Rule> rules = new ArrayList<>();
        for (Map.Entry<Integer, List<String>> entry : keywords.entrySet()) {
            int priority = entry.getKey();
            rules.add(new DirectionRuleCatalog.Rule(priority, directions.get(priority),
                    families.get(priority), List.copyOf(entry.getValue())));
        }
        rules.sort(Comparator.comparingInt(DirectionRuleCatalog.Rule::priority));
        return List.copyOf(rules);
    }

    private Map<String, String> loadDirectionFamily() {
        try {
            return mergeDirectionFamily(careerMarketMapper.listDirectionParents());
        } catch (RuntimeException ex) {
            log.warn("read career_directions failed, fallback to built-in direction mapping: {}",
                    ex.getMessage());
            return DIRECTION_FAMILY;
        }
    }

    /** 内置映射打底，数据库里有父级的方向覆盖它；空值忽略，避免把技术方向映射成 null。 */
    static Map<String, String> mergeDirectionFamily(List<DirectionParentRow> rows) {
        Map<String, String> merged = new LinkedHashMap<>(DIRECTION_FAMILY);
        if (rows != null) {
            for (DirectionParentRow row : rows) {
                if (row == null || row.code == null || row.parentCode == null
                        || row.parentCode.isBlank()) {
                    continue;
                }
                merged.put(row.code, row.parentCode.trim());
            }
        }
        return Map.copyOf(merged);
    }

    private static String normalizeFamily(String value) {
        if (blank(value)) {
            return null;
        }
        String family = value.trim().toUpperCase(Locale.ROOT);
        if (FAMILY_CODES.contains(family)) {
            return family;
        }
        return switch (family) {
            case "DATA", "IT", "ENGINEERING", "R&D" -> "TECH";
            case "PRODUCT", "DESIGN", "PRODUCT_DESIGN" -> "PRODUCT_DESIGN";
            case "OPERATION", "OPERATIONS" -> "OPERATIONS";
            case "SALES", "MARKETING", "MARKETING_SALES" -> "MARKETING_SALES";
            case "HR", "ADMIN", "LEGAL", "CORPORATE" -> "CORPORATE";
            case "SUPPLY", "LOGISTICS", "MANUFACTURING", "SUPPLY_CHAIN" -> "SUPPLY_CHAIN";
            case "EDUCATION", "HEALTH", "EDUCATION_HEALTH" -> "EDUCATION_HEALTH";
            case "FINANCE", "INVESTMENT" -> "FINANCE";
            default -> null;
        };
    }

    private static String seniority(String title) {
        String text = title.toLowerCase(Locale.ROOT);
        if (containsAny(text, "实习", "校招", "应届")) {
            return "JUNIOR";
        }
        if (containsAny(text, "高级", "资深", "专家", "主管", "总监", "负责人", "senior", "lead")) {
            return "SENIOR";
        }
        if (containsAny(text, "初级", "助理", "专员", "junior")) {
            return "JUNIOR";
        }
        if (containsAny(text, "中级", "mid")) {
            return "MID";
        }
        return "UNKNOWN";
    }

    private static boolean containsAny(String text, List<String> keywords) {
        for (String keyword : keywords) {
            if (text.contains(keyword)) {
                return true;
            }
        }
        return false;
    }

    private static boolean containsAny(String text, String... keywords) {
        for (String keyword : keywords) {
            if (text.contains(keyword)) {
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------
    // 工具
    // ------------------------------------------------------------------

    private static String sourceHash(JobEntity job, String title) {
        if (!blank(job.dedupeHash)) {
            return job.dedupeHash.trim();
        }
        String fingerprint = (job.company == null ? "" : job.company.trim()) + "|"
                + title.trim() + "|" + (job.city == null ? "" : job.city.trim());
        return sha1Hex(fingerprint.toLowerCase(Locale.ROOT));
    }

    private static String sha1Hex(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-1")
                    .digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder builder = new StringBuilder(digest.length * 2);
            for (byte item : digest) {
                builder.append(String.format("%02x", item));
            }
            return builder.toString();
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-1 unavailable", ex);
        }
    }

    private static String truncate(String value, int maxLength) {
        if (value == null) {
            return "";
        }
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }

    private static String truncateOrNull(String value, int maxLength) {
        if (blank(value)) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.length() <= maxLength ? trimmed : trimmed.substring(0, maxLength);
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }

    record Classification(String familyCode, String directionCode, String seniority) {
    }

    public record JobClassification(String familyCode, String directionCode, String seniority) {
    }

    public record IngestResult(long jobId, Long clusterId, Long sampleId, int capabilityCount,
            boolean ingested) {

        static IngestResult skipped(long jobId) {
            return new IngestResult(jobId, null, null, 0, false);
        }
    }

    public record RebuildResult(int scanned, int ingested, int skipped, int failed,
            int clusters, int activeSamples) {
    }
}
