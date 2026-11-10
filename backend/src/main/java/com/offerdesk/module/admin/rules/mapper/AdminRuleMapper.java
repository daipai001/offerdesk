package com.offerdesk.module.admin.rules.mapper;

import com.offerdesk.module.admin.rules.domain.entity.RuleVersionRowEntity;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/**
 * 管理端规则版本（rule_versions）读写。
 *
 * <p>同一类型同时只有一个 PUBLISHED 版本：发布/回滚时先把旧的 PUBLISHED 归档。
 * rule_type + version 唯一，重复创建草稿返回 409。
 */
@Mapper
public interface AdminRuleMapper {

    String COLUMNS = "rv.id, rv.rule_type, rv.version, rv.version_no, rv.status, rv.rule_count, rv.note, "
            + "rv.snapshot, ca.email AS created_by, pa.email AS published_by, rv.created_by_admin_id, "
            + "rv.published_by_admin_id, rv.created_at, rv.published_at, rv.updated_at ";

    String FROM = "FROM rule_versions rv "
            + "LEFT JOIN admin_users ca ON ca.id = rv.created_by_admin_id "
            + "LEFT JOIN admin_users pa ON pa.id = rv.published_by_admin_id ";

    /** 版本列表：按 version_no 倒序（数值比较，避免 v9 > v10 的字符串错误）。 */
    @Select("SELECT " + COLUMNS + FROM + "WHERE rv.rule_type = #{type} ORDER BY rv.version_no DESC, rv.id DESC")
    List<RuleVersionRowEntity> listByType(@Param("type") String type);

    @Select("SELECT " + COLUMNS + FROM + "WHERE rv.id = #{id}")
    RuleVersionRowEntity findById(@Param("id") long id);

    @Select("SELECT id FROM rule_versions WHERE rule_type = #{type} AND version = #{version} LIMIT 1")
    Long findIdByTypeVersion(@Param("type") String type, @Param("version") String version);

    @Select("SELECT COALESCE(MAX(version_no), 0) FROM rule_versions WHERE rule_type = #{type}")
    int maxVersionNo(@Param("type") String type);

    /**
     * 锁住某一类型的最新版本行，作为「发布/回滚」的类型级互斥锁。
     * 同一类型同一时刻只应该有一个 PUBLISHED 版本，两个管理员并发发布时
     * 各自先归档再标记的顺序会互相穿插，可能留下两条 PUBLISHED；
     * 这里让第二个事务在锁上等待，等它拿到锁时前一次发布已提交，重新读到的状态才是准的。
     */
    @Select("SELECT id FROM rule_versions WHERE rule_type = #{type} "
            + "ORDER BY version_no DESC, id DESC LIMIT 1 FOR UPDATE")
    Long lockLatest(@Param("type") String type);

    /** 同一类型中 version_no 小于给定值的最近一个版本，用于 diff 对比。 */
    @Select("SELECT " + COLUMNS + FROM
            + "WHERE rv.rule_type = #{type} AND rv.version_no < #{versionNo} "
            + "ORDER BY rv.version_no DESC LIMIT 1")
    RuleVersionRowEntity findPrevious(@Param("type") String type, @Param("versionNo") int versionNo);

    @Insert("INSERT INTO rule_versions (rule_type, version, version_no, status, rule_count, note, snapshot, "
            + "created_by_admin_id, published_by_admin_id, published_at) "
            + "VALUES (#{ruleType}, #{version}, #{versionNo}, #{status}, #{ruleCount}, #{note}, #{snapshot}, "
            + "#{createdByAdminId}, #{publishedByAdminId}, #{publishedAt})")
    @Options(useGeneratedKeys = true, keyProperty = "id", keyColumn = "id")
    int insert(RuleVersionRowEntity row);

    /** 发布草稿：只允许 DRAFT → PUBLISHED，返回 0 表示状态已变。 */
    @Update("UPDATE rule_versions SET status = 'PUBLISHED', published_by_admin_id = #{adminId}, "
            + "published_at = #{publishedAt}, updated_at = CURRENT_TIMESTAMP(3) "
            + "WHERE id = #{id} AND status = 'DRAFT'")
    int markPublished(@Param("id") long id, @Param("adminId") long adminId,
            @Param("publishedAt") LocalDateTime publishedAt);

    /** 把同类型除当前版本外的 PUBLISHED 版本归档，保证「同一时刻只有一个发布版」。 */
    @Update("UPDATE rule_versions SET status = 'ARCHIVED', updated_at = CURRENT_TIMESTAMP(3) "
            + "WHERE rule_type = #{type} AND status = 'PUBLISHED' AND id <> #{excludeId}")
    int archivePublished(@Param("type") String type, @Param("excludeId") long excludeId);

    /**
     * 整份替换草稿内容；只允许 DRAFT，返回 0 表示状态已变（被发布或被并发改掉）。
     */
    @Update("UPDATE rule_versions SET rule_count = #{ruleCount}, note = #{note}, snapshot = #{snapshot}, "
            + "updated_at = CURRENT_TIMESTAMP(3) "
            + "WHERE id = #{id} AND status = 'DRAFT'")
    int updateDraft(@Param("id") long id, @Param("ruleCount") int ruleCount,
            @Param("note") String note, @Param("snapshot") String snapshot);

    // ------------------------------------------------------------------
    // 发布/回滚时把快照物化到规则表（先停用其它版本行，再插入本版本行）
    // ------------------------------------------------------------------

    /** 停用其它版本的岗位族行；不物理删除，保留历史版本回溯能力。 */
    @Update("UPDATE job_family_rules SET enabled = 0 WHERE version <> #{version}")
    int disableOtherJobFamilies(@Param("version") String version);

    @Insert("INSERT INTO job_family_rules (family, parent_family, keywords, version, version_no, "
            + "enabled, rule_version_id) VALUES (#{family}, #{parent}, #{keywords}, #{version}, "
            + "#{versionNo}, #{enabled}, #{ruleVersionId})")
    int insertJobFamily(@Param("family") String family, @Param("parent") String parent,
            @Param("keywords") String keywords, @Param("version") String version,
            @Param("versionNo") int versionNo, @Param("enabled") boolean enabled,
            @Param("ruleVersionId") long ruleVersionId);

    /** 停用其它版本的技能别名行。 */
    @Update("UPDATE skill_alias_rules SET enabled = 0 WHERE version <> #{version}")
    int disableOtherSkillAliases(@Param("version") String version);

    @Insert("INSERT INTO skill_alias_rules (canonical_skill, alias, normalized_alias, version, version_no, "
            + "enabled, rule_version_id) VALUES (#{canonicalSkill}, #{alias}, #{normalizedAlias}, #{version}, "
            + "#{versionNo}, #{enabled}, #{ruleVersionId})")
    int insertSkillAlias(@Param("canonicalSkill") String canonicalSkill,
            @Param("alias") String alias, @Param("normalizedAlias") String normalizedAlias,
            @Param("version") String version, @Param("versionNo") int versionNo,
            @Param("enabled") boolean enabled, @Param("ruleVersionId") long ruleVersionId);

    /** 物化后校验行数，与 rule_versions.rule_count 对账。 */
    @Select("SELECT COUNT(*) FROM job_family_rules WHERE rule_version_id = #{ruleVersionId}")
    long countJobFamiliesByRuleVersion(@Param("ruleVersionId") long ruleVersionId);

    @Select("SELECT COUNT(*) FROM skill_alias_rules WHERE rule_version_id = #{ruleVersionId}")
    long countSkillAliasesByRuleVersion(@Param("ruleVersionId") long ruleVersionId);
}