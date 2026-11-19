package com.offerdesk.module.admin.rules.service.impl;

import com.offerdesk.module.admin.rules.service.AdminRuleService;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.offerdesk.module.admin.rules.domain.dto.RuleDraftCreateRequest;
import com.offerdesk.module.admin.rules.domain.dto.RuleDraftUpdateRequest;
import com.offerdesk.module.admin.rules.domain.entity.RuleVersionRowEntity;
import com.offerdesk.module.admin.rules.mapper.AdminRuleMapper;
import com.offerdesk.module.admin.auth.security.AdminContext;
import com.offerdesk.module.admin.rules.domain.vo.RuleDiffVO;
import com.offerdesk.module.admin.rules.domain.vo.RuleVersionDetailVO;
import com.offerdesk.module.admin.rules.domain.vo.RuleVersionPageVO;
import com.offerdesk.module.admin.rules.domain.vo.RuleVersionVO;
import com.offerdesk.common.api.BizException;
import com.offerdesk.common.api.ErrorCode;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.offerdesk.module.admin.audit.service.AdminAuditService;
import com.offerdesk.module.admin.rules.service.RuleSnapshotCodec;

import com.offerdesk.common.util.Strings;
import com.offerdesk.module.admin.auth.security.AdminPermissions;
/**
 * 管理端规则版本治理：草稿、详情、diff、发布、回滚。
 *
 * <p>五条规则：
 * <ol>
 *   <li>草稿内容必须是 schema v2 快照（对象数组），校验与归一见
 *       {@link RuleSnapshotCodec}；规范化后的快照才是物化依据；</li>
 *   <li>同一类型（JOB_FAMILY / SKILL_ALIAS）同一时刻只有一个 PUBLISHED 版本，
 *       发布/回滚时自动把旧的 PUBLISHED 归档；</li>
 *   <li>发布/回滚在同一事务内把快照物化到 job_family_rules / skill_alias_rules
 *       （先停用其它版本行，再插入本版本行，最后校验行数），发布失败整体回滚；</li>
 *   <li>回滚不修改历史版本，而是复制目标版本内容生成一个新的发布版本（审计可追溯）；</li>
 *   <li>所有写操作记审计（RULE_DRAFT_CREATE / RULE_PUBLISH / RULE_ROLLBACK）。</li>
 * </ol>
 */
@Service
public class AdminRuleServiceImpl implements AdminRuleService {

    private static final Set<String> TYPES = Set.of("JOB_FAMILY", "SKILL_ALIAS");

    private final AdminRuleMapper adminRuleMapper;
    private final AdminAuditService adminAuditService;
    private final ObjectMapper objectMapper;

    public AdminRuleServiceImpl(AdminRuleMapper adminRuleMapper, AdminAuditService adminAuditService,
            ObjectMapper objectMapper) {
        this.adminRuleMapper = adminRuleMapper;
        this.adminAuditService = adminAuditService;
        this.objectMapper = objectMapper;
    }

    /** 版本列表：按 version_no 倒序返回全量（契约无游标）。 */
    public RuleVersionPageVO list(String type) {
        String typeFilter = validateType(type);
        List<RuleVersionRowEntity> rows = adminRuleMapper.listByType(typeFilter);
        return new RuleVersionPageVO(rows.stream().map(RuleVersionVO::of).toList(), rows.size());
    }

    /** 详情：附带解析后的 snapshot。 */
    public RuleVersionDetailVO detail(long id) {
        RuleVersionRowEntity row = require(id);
        return RuleVersionDetailVO.of(row, parseSnapshot(row.snapshot));
    }

    /** diff：与同类型「上一版」比较，输出新增、移除与内容变化三类。 */
    public RuleDiffVO diff(long id) {
        RuleVersionRowEntity current = require(id);
        int versionNo = current.versionNo == null ? 0 : current.versionNo;
        RuleVersionRowEntity previous = adminRuleMapper.findPrevious(current.ruleType, versionNo);
        if ("JOB_FAMILY".equals(current.ruleType)) {
            return jobFamilyDiff(current, previous);
        }
        return skillAliasDiff(current, previous);
    }

    /** 创建草稿：同类型同版本号唯一；version_no 取当前最大值 +1。 */
    @Transactional
    public RuleVersionVO createDraft(RuleDraftCreateRequest request, String ip) {
        AdminContext.requirePermission(AdminPermissions.RULE_WRITE);
        String type = validateType(request.type());
        String version = request.version().trim();
        String note = Strings.blankToNull(request.note());
        // schema v2 校验：失败直接 400；通过后写规范化快照，发布时不再依赖原始输入
        List<Map<String, Object>> rules = normalizedRules(type, request.snapshot());
        if (adminRuleMapper.findIdByTypeVersion(type, version) != null) {
            throw new BizException(ErrorCode.DUPLICATE_RESOURCE, "该类型下版本已存在：" + version);
        }

        RuleVersionRowEntity row = new RuleVersionRowEntity();
        row.ruleType = type;
        row.version = version;
        row.versionNo = adminRuleMapper.maxVersionNo(type) + 1;
        row.status = "DRAFT";
        row.ruleCount = rules.size();
        row.note = note;
        row.snapshot = toJson(RuleSnapshotCodec.envelope(rules));
        row.createdByAdminId = AdminContext.requireAdminId();
        try {
            adminRuleMapper.insert(row);
        } catch (DuplicateKeyException ex) {
            // 并发下唯一键兜底：两个管理员同时创建同版本时只有一个成功
            throw new BizException(ErrorCode.DUPLICATE_RESOURCE, "该类型下版本已存在：" + version);
        }

        adminAuditService.log(null, "RULE_DRAFT_CREATE", "RULE_VERSION", row.id, "SUCCESS",
                Map.of("type", type, "version", version, "rules", rules.size()), ip);
        return RuleVersionVO.of(adminRuleMapper.findById(row.id));
    }

    /**
     * 编辑草稿：整份快照覆盖替换（前端做行级编辑，后端仍按版本整体校验与落库）。
     * 只有 DRAFT 可改；已发布/已归档版本要改内容必须先新建草稿。
     */
    @Transactional
    public RuleVersionVO updateDraft(long id, RuleDraftUpdateRequest request, String ip) {
        AdminContext.requirePermission(AdminPermissions.RULE_WRITE);
        RuleVersionRowEntity row = require(id);
        if (!"DRAFT".equals(row.status)) {
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION, "只有草稿版本可以编辑，已发布版本请新建草稿");
        }
        List<Map<String, Object>> rules = normalizedRules(row.ruleType, request.snapshot());
        String note = request.note() == null ? row.note : Strings.blankToNull(request.note());
        if (adminRuleMapper.updateDraft(id, rules.size(), note,
                toJson(RuleSnapshotCodec.envelope(rules))) == 0) {
            // 并发：另一个管理员刚把它发布掉
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION, "版本状态已变更，请刷新后重试");
        }
        adminAuditService.log(null, "RULE_DRAFT_UPDATE", "RULE_VERSION", id, "SUCCESS",
                Map.of("type", row.ruleType, "version", row.version, "rules", rules.size()), ip);
        return RuleVersionVO.of(require(id));
    }

    /** 发布：只允许草稿；先物化规则行，再归档旧的 PUBLISHED 版本。 */
    @Transactional
    public RuleVersionVO publish(long id, String ip) {
        AdminContext.requirePermission(AdminPermissions.RULE_PUBLISH);
        RuleVersionRowEntity row = require(id);
        // 类型级互斥：并发发布同一类型的两个草稿时，「各自先归档再标记」的顺序会互相穿插，
        // 可能留下两条 PUBLISHED。锁住后再读一次，拿到的才是前一个事务提交后的状态
        adminRuleMapper.lockLatest(row.ruleType);
        row = require(id);
        if ("PUBLISHED".equals(row.status)) {
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION, "该版本已经是发布版本");
        }
        if (!"DRAFT".equals(row.status)) {
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION, "只有草稿版本可以发布，已归档版本请用回滚");
        }
        // 物化失败（快照损坏 / 行数不一致）直接抛错，整个事务回滚，草稿仍是 DRAFT
        materialize(row);
        adminRuleMapper.archivePublished(row.ruleType, id);
        if (adminRuleMapper.markPublished(id, AdminContext.requireAdminId(),
                LocalDateTime.now(ZoneOffset.UTC)) == 0) {
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION, "版本状态已变更，请刷新后重试");
        }
        adminAuditService.log(null, "RULE_PUBLISH", "RULE_VERSION", id, "SUCCESS",
                Map.of("type", row.ruleType, "version", row.version), ip);
        return RuleVersionVO.of(require(id));
    }

    /** 回滚：复制目标版本内容生成一个新的发布版本，不修改历史版本。 */
    @Transactional
    public RuleVersionVO rollback(long id, String ip) {
        AdminContext.requirePermission(AdminPermissions.RULE_ROLLBACK);
        RuleVersionRowEntity target = require(id);
        // 与发布共用同一把类型级锁：回滚也是「归档已有的 PUBLISHED + 生成新的 PUBLISHED」，
        // 不加锁会与并发的发布互相互相覆盖，version_no 也可能取到同一个值
        adminRuleMapper.lockLatest(target.ruleType);
        target = require(id);
        if ("DRAFT".equals(target.status)) {
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION, "草稿版本不能回滚，请先发布或用发布操作");
        }
        if ("PUBLISHED".equals(target.status)) {
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION, "目标版本已是当前发布版本");
        }

        int nextNo = adminRuleMapper.maxVersionNo(target.ruleType) + 1;
        long adminId = AdminContext.requireAdminId();
        RuleVersionRowEntity copy = new RuleVersionRowEntity();
        copy.ruleType = target.ruleType;
        copy.version = "v" + nextNo;
        copy.versionNo = nextNo;
        copy.status = "PUBLISHED";
        copy.ruleCount = target.ruleCount;
        copy.note = "回滚至 " + target.version;
        copy.snapshot = target.snapshot;
        copy.createdByAdminId = adminId;
        copy.publishedByAdminId = adminId;
        copy.publishedAt = LocalDateTime.now(ZoneOffset.UTC);
        try {
            adminRuleMapper.insert(copy);
        } catch (DuplicateKeyException ex) {
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION, "版本号生成冲突，请重试");
        }
        materialize(copy);
        adminRuleMapper.archivePublished(target.ruleType, copy.id);

        adminAuditService.log(null, "RULE_ROLLBACK", "RULE_VERSION", copy.id, "SUCCESS",
                Map.of("type", target.ruleType, "from", target.version, "to", copy.version), ip);
        return RuleVersionVO.of(require(copy.id));
    }

    // ------------------------------------------------------------------
    // 快照 → 规则行
    // ------------------------------------------------------------------

    /**
     * 把快照物化成规则表的当前生效行：
     * 停用其它版本行（保留回溯，不物理删除）→ 插入本版本行 → 校验行数。
     *
     * <p>运行时查找逻辑无需改动：两张规则表都是
     * {@code enabled = 1 ORDER BY version_no DESC LIMIT 1}。
     */
    private void materialize(RuleVersionRowEntity version) {
        Map<String, Object> snapshot = parseSnapshot(version.snapshot);
        int versionNo = version.versionNo == null ? 0 : version.versionNo;
        if ("JOB_FAMILY".equals(version.ruleType)) {
            List<RuleSnapshotCodec.JobFamilyRule> rules = RuleSnapshotCodec.jobFamilies(snapshot);
            adminRuleMapper.disableOtherJobFamilies(version.version);
            for (RuleSnapshotCodec.JobFamilyRule rule : rules) {
                adminRuleMapper.insertJobFamily(rule.family(), rule.parent(), toJson(rule.keywords()),
                        version.version, versionNo, rule.enabled(), version.id);
            }
            long inserted = adminRuleMapper.countJobFamiliesByRuleVersion(version.id);
            requireRuleCount(version, inserted, rules.size());
            return;
        }
        List<RuleSnapshotCodec.SkillAliasRule> rules = RuleSnapshotCodec.skillAliases(snapshot);
        adminRuleMapper.disableOtherSkillAliases(version.version);
        for (RuleSnapshotCodec.SkillAliasRule rule : rules) {
            adminRuleMapper.insertSkillAlias(rule.canonical(), rule.alias(), rule.normalizedAlias(),
                    version.version, versionNo, rule.enabled(), version.id);
        }
        long inserted = adminRuleMapper.countSkillAliasesByRuleVersion(version.id);
        requireRuleCount(version, inserted, rules.size());
    }

    private static void requireRuleCount(RuleVersionRowEntity version, long inserted, int expected) {
        if (inserted != expected || (version.ruleCount != null && version.ruleCount != expected)) {
            throw new IllegalStateException("规则物化行数与 rule_count 不一致：versionId=" + version.id
                    + " inserted=" + inserted + " expected=" + expected + " rule_count=" + version.ruleCount);
        }
    }

    // ------------------------------------------------------------------
    // diff
    // ------------------------------------------------------------------

    private RuleDiffVO jobFamilyDiff(RuleVersionRowEntity current, RuleVersionRowEntity previous) {
        Map<String, RuleSnapshotCodec.JobFamilyRule> currentRules = jobFamiliesOf(current);
        Map<String, RuleSnapshotCodec.JobFamilyRule> previousRules = previous == null
                ? Map.of() : jobFamiliesOf(previous);
        List<String> added = new ArrayList<>();
        List<String> removed = new ArrayList<>();
        List<String> modified = new ArrayList<>();
        for (Map.Entry<String, RuleSnapshotCodec.JobFamilyRule> entry : currentRules.entrySet()) {
            RuleSnapshotCodec.JobFamilyRule before = previousRules.get(entry.getKey());
            if (before == null) {
                added.add(RuleSnapshotCodec.display(entry.getValue()));
            } else if (!RuleSnapshotCodec.same(before, entry.getValue())) {
                modified.add(RuleSnapshotCodec.change(entry.getValue(), before, entry.getValue()));
            }
        }
        for (Map.Entry<String, RuleSnapshotCodec.JobFamilyRule> entry : previousRules.entrySet()) {
            if (!currentRules.containsKey(entry.getKey())) {
                removed.add(RuleSnapshotCodec.display(entry.getValue()));
            }
        }
        return new RuleDiffVO(added, removed, modified);
    }

    private RuleDiffVO skillAliasDiff(RuleVersionRowEntity current, RuleVersionRowEntity previous) {
        Map<String, RuleSnapshotCodec.SkillAliasRule> currentRules = skillAliasesOf(current);
        Map<String, RuleSnapshotCodec.SkillAliasRule> previousRules = previous == null
                ? Map.of() : skillAliasesOf(previous);
        List<String> added = new ArrayList<>();
        List<String> removed = new ArrayList<>();
        List<String> modified = new ArrayList<>();
        for (Map.Entry<String, RuleSnapshotCodec.SkillAliasRule> entry : currentRules.entrySet()) {
            RuleSnapshotCodec.SkillAliasRule before = previousRules.get(entry.getKey());
            if (before == null) {
                added.add(RuleSnapshotCodec.display(entry.getValue()));
            } else if (!RuleSnapshotCodec.same(before, entry.getValue())) {
                modified.add(RuleSnapshotCodec.change(entry.getValue(), before, entry.getValue()));
            }
        }
        for (Map.Entry<String, RuleSnapshotCodec.SkillAliasRule> entry : previousRules.entrySet()) {
            if (!currentRules.containsKey(entry.getKey())) {
                removed.add(RuleSnapshotCodec.display(entry.getValue()));
            }
        }
        return new RuleDiffVO(added, removed, modified);
    }

    private Map<String, RuleSnapshotCodec.JobFamilyRule> jobFamiliesOf(RuleVersionRowEntity row) {
        Map<String, RuleSnapshotCodec.JobFamilyRule> map = new LinkedHashMap<>();
        for (RuleSnapshotCodec.JobFamilyRule rule : RuleSnapshotCodec.jobFamilies(parseSnapshot(row.snapshot))) {
            map.put(rule.family(), rule);
        }
        return map;
    }

    private Map<String, RuleSnapshotCodec.SkillAliasRule> skillAliasesOf(RuleVersionRowEntity row) {
        Map<String, RuleSnapshotCodec.SkillAliasRule> map = new LinkedHashMap<>();
        for (RuleSnapshotCodec.SkillAliasRule rule : RuleSnapshotCodec.skillAliases(parseSnapshot(row.snapshot))) {
            map.put(rule.normalizedAlias(), rule);
        }
        return map;
    }

    // ------------------------------------------------------------------

    private RuleVersionRowEntity require(long id) {
        RuleVersionRowEntity row = adminRuleMapper.findById(id);
        if (row == null) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        return row;
    }

    private String validateType(String type) {
        String value = Strings.blankToNull(type);
        if (value == null) {
            throw new BizException(ErrorCode.INVALID_PARAM, "type 必填");
        }
        if (!TYPES.contains(value)) {
            throw new BizException(ErrorCode.INVALID_PARAM, "type 非法");
        }
        return value;
    }

    /** 校验并规范化快照，返回写库用的规则对象数组。 */
    private List<Map<String, Object>> normalizedRules(String type, Map<String, Object> snapshot) {
        if ("JOB_FAMILY".equals(type)) {
            return RuleSnapshotCodec.jobFamilies(snapshot).stream()
                    .map(RuleSnapshotCodec::toMap).toList();
        }
        return RuleSnapshotCodec.skillAliases(snapshot).stream()
                .map(RuleSnapshotCodec::toMap).toList();
    }

    private Map<String, Object> parseSnapshot(String snapshot) {
        if (snapshot == null || snapshot.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(snapshot, new TypeReference<Map<String, Object>>() {
            });
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("规则快照 JSON 损坏：" + ex.getOriginalMessage(), ex);
        }
    }

    private String toJson(Object value) {
        if (value == null) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("规则快照序列化失败：" + ex.getOriginalMessage(), ex);
        }
    }

}
