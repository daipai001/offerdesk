package com.offerdesk.module.user.resume.mapper;

import com.offerdesk.module.user.resume.domain.entity.ResumeEntity;
import com.offerdesk.module.user.resume.domain.entity.ResumeItemEntity;
import com.offerdesk.module.user.resume.domain.entity.ResumeSummaryRow;
import com.offerdesk.module.user.resume.domain.entity.ResumeVersionContext;
import com.offerdesk.module.user.resume.domain.entity.ResumeVersionEntity;
import java.util.List;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/**
 * 简历、能力条目与简历版本的 MyBatis Mapper。
 * 简历删除使用 deleted_at 软删；能力条目删除同样软删，历史快照保存在 resume_versions.item_snapshot。
 * 查询统一按 user_id + resume_id 收敛，避免多份简历之间互相影响。
 */
@Mapper
public interface ResumeMapper {

    String RESUME_COLUMNS = "id, user_id, name, is_current, created_at, updated_at, deleted_at ";

    /** 当前简历：没有时返回 null，由 Service 决定是否懒创建。 */
    @Select("SELECT " + RESUME_COLUMNS + "FROM resumes WHERE user_id = #{userId} "
            + "AND deleted_at IS NULL AND is_current = 1 LIMIT 1")
    ResumeEntity findCurrentResume(@Param("userId") long userId);

    @Select("SELECT " + RESUME_COLUMNS + "FROM resumes WHERE id = #{id} AND user_id = #{userId} "
            + "AND deleted_at IS NULL LIMIT 1")
    ResumeEntity findResume(@Param("userId") long userId, @Param("id") long id);

    /** 历史报告/投递展示用：即使简历已软删，也保留名称。 */
    @Select("SELECT " + RESUME_COLUMNS + "FROM resumes WHERE id = #{id} AND user_id = #{userId} LIMIT 1")
    ResumeEntity findResumeIncludingDeleted(@Param("userId") long userId, @Param("id") long id);

    @Select("SELECT " + RESUME_COLUMNS + "FROM resumes WHERE user_id = #{userId} AND deleted_at IS NULL "
            + "ORDER BY is_current DESC, id")
    List<ResumeEntity> listResumes(@Param("userId") long userId);

    /** 简历列表聚合查询：默认版本、版本数、条目数一次带出。 */
    @Select("SELECT r.id, r.name, r.is_current, "
            + "(SELECT COUNT(*) FROM resume_items ri WHERE ri.user_id = r.user_id "
            + "AND ri.resume_id = r.id AND ri.deleted_at IS NULL) AS item_count, "
            + "(SELECT rv.id FROM resume_versions rv WHERE rv.user_id = r.user_id "
            + "AND rv.resume_id = r.id AND rv.is_default = 1 AND rv.archived_at IS NULL LIMIT 1) AS default_version_id, "
            + "(SELECT rv.name FROM resume_versions rv WHERE rv.user_id = r.user_id "
            + "AND rv.resume_id = r.id AND rv.is_default = 1 AND rv.archived_at IS NULL LIMIT 1) AS default_version_name, "
            + "(SELECT COUNT(*) FROM resume_versions rv WHERE rv.user_id = r.user_id "
            + "AND rv.resume_id = r.id AND rv.archived_at IS NULL) AS version_count, r.updated_at "
            + "FROM resumes r WHERE r.user_id = #{userId} AND r.deleted_at IS NULL "
            + "ORDER BY r.is_current DESC, r.id")
    List<ResumeSummaryRow> listResumeSummaries(@Param("userId") long userId);

    @Select("SELECT COUNT(*) FROM resumes WHERE user_id = #{userId} AND deleted_at IS NULL")
    int countResumes(@Param("userId") long userId);

    @Select("SELECT COUNT(*) FROM resumes WHERE user_id = #{userId} AND deleted_at IS NULL "
            + "AND name = #{name}")
    int countResumesByName(@Param("userId") long userId, @Param("name") String name);

    /** 新简历默认设为当前，方便用户立刻开始编辑。 */
    @Insert("INSERT INTO resumes (user_id, name, is_current) VALUES (#{userId}, #{name}, 1)")
    @Options(useGeneratedKeys = true, keyProperty = "id", keyColumn = "id")
    int insertResume(ResumeEntity resume);

    @Update("UPDATE resumes SET name = #{name}, updated_at = CURRENT_TIMESTAMP(3) "
            + "WHERE id = #{id} AND user_id = #{userId} AND deleted_at IS NULL")
    int renameResume(@Param("userId") long userId, @Param("id") long id, @Param("name") String name);

    @Update("UPDATE resumes SET is_current = 0 WHERE user_id = #{userId} AND is_current = 1")
    int clearCurrentResume(@Param("userId") long userId);

    @Update("UPDATE resumes SET is_current = 1, updated_at = CURRENT_TIMESTAMP(3) "
            + "WHERE id = #{id} AND user_id = #{userId} AND deleted_at IS NULL")
    int markCurrentResume(@Param("userId") long userId, @Param("id") long id);

    @Update("UPDATE resumes SET deleted_at = CURRENT_TIMESTAMP(3), is_current = 0 "
            + "WHERE id = #{id} AND user_id = #{userId} AND deleted_at IS NULL")
    int softDeleteResume(@Param("userId") long userId, @Param("id") long id);

    /**
     * 锁住一条简历，串行化快照生成、优化版本写入和简历删除。
     * 返回 null 表示简历不存在、已删除或不属于当前用户。
     */
    @Select("SELECT id FROM resumes WHERE id = #{id} AND user_id = #{userId} "
            + "AND deleted_at IS NULL FOR UPDATE")
    Long lockResume(@Param("userId") long userId, @Param("id") long id);

    /** 条目/版本变化时刷新简历更新时间，供列表排序和展示使用。 */
    @Update("UPDATE resumes SET updated_at = CURRENT_TIMESTAMP(3) "
            + "WHERE id = #{id} AND user_id = #{userId} AND deleted_at IS NULL")
    int touchResume(@Param("userId") long userId, @Param("id") long id);

    String ITEM_COLUMNS = "id, user_id, resume_id, category, title, content, metrics, skill_tags, raw_tags, "
            + "version, created_at, updated_at, deleted_at ";

    @Select("SELECT " + ITEM_COLUMNS + "FROM resume_items WHERE user_id = #{userId} "
            + "AND resume_id = #{resumeId} AND deleted_at IS NULL ORDER BY created_at DESC, id DESC")
    List<ResumeItemEntity> listItems(@Param("userId") long userId, @Param("resumeId") long resumeId);

    @Select("SELECT " + ITEM_COLUMNS + "FROM resume_items WHERE id = #{id} AND user_id = #{userId} "
            + "AND deleted_at IS NULL LIMIT 1")
    ResumeItemEntity findItem(@Param("userId") long userId, @Param("id") long id);

    @Insert("INSERT INTO resume_items (user_id, resume_id, category, title, content, metrics, skill_tags, "
            + "raw_tags, version) VALUES (#{userId}, #{resumeId}, #{category}, #{title}, #{content}, "
            + "#{metrics}, #{skillTags}, #{rawTags}, 1)")
    @Options(useGeneratedKeys = true, keyProperty = "id", keyColumn = "id")
    int insertItem(ResumeItemEntity item);

    @Update("UPDATE resume_items SET category = #{category}, title = #{title}, content = #{content}, "
            + "metrics = #{metrics}, skill_tags = #{skillTags}, raw_tags = #{rawTags}, "
            + "version = version + 1, updated_at = CURRENT_TIMESTAMP(3) "
            + "WHERE id = #{id} AND user_id = #{userId} AND version = #{version} AND deleted_at IS NULL")
    int updateItem(ResumeItemEntity item);

    @Update("UPDATE resume_items SET deleted_at = CURRENT_TIMESTAMP(3), version = version + 1, "
            + "updated_at = CURRENT_TIMESTAMP(3) WHERE id = #{id} AND user_id = #{userId} "
            + "AND deleted_at IS NULL")
    int softDeleteItem(@Param("userId") long userId, @Param("id") long id);

    /** 删除简历时一并软删其条目，避免条目留在已删除的简历下。 */
    @Update("UPDATE resume_items SET deleted_at = CURRENT_TIMESTAMP(3), version = version + 1, "
            + "updated_at = CURRENT_TIMESTAMP(3) WHERE user_id = #{userId} "
            + "AND resume_id = #{resumeId} AND deleted_at IS NULL")
    int softDeleteItemsByResume(@Param("userId") long userId, @Param("resumeId") long resumeId);

    /**
     * 按别名查标准技能名。规则表为空或没有命中时，Service 会退回用户原始标签。
     */
    @Select("SELECT canonical_skill FROM skill_alias_rules WHERE normalized_alias = #{normalizedAlias} "
            + "AND enabled = 1 ORDER BY version_no DESC LIMIT 1")
    String findCanonicalSkill(@Param("normalizedAlias") String normalizedAlias);

    String VERSION_COLUMNS = "id, user_id, resume_id, name, item_snapshot, is_default, created_at, archived_at ";

    @Select("SELECT " + VERSION_COLUMNS + "FROM resume_versions WHERE user_id = #{userId} "
            + "AND resume_id = #{resumeId} AND archived_at IS NULL ORDER BY created_at DESC, id DESC")
    List<ResumeVersionEntity> listVersions(@Param("userId") long userId, @Param("resumeId") long resumeId);

    @Select("SELECT " + VERSION_COLUMNS + "FROM resume_versions WHERE id = #{id} AND user_id = #{userId} "
            + "AND archived_at IS NULL LIMIT 1")
    ResumeVersionEntity findVersion(@Param("userId") long userId, @Param("id") long id);

    /** 历史报告改判用：允许读取已归档版本，但仍按用户隔离。 */
    @Select("SELECT " + VERSION_COLUMNS + "FROM resume_versions WHERE id = #{id} AND user_id = #{userId} LIMIT 1")
    ResumeVersionEntity findVersionIncludingArchived(@Param("userId") long userId, @Param("id") long id);

    /** 新匹配、新投递、新优化只允许使用未删除简历下的版本。 */
    @Select("SELECT rv.id, rv.user_id, rv.resume_id, rv.name, rv.item_snapshot, rv.is_default, rv.created_at, "
            + "rv.archived_at FROM resume_versions rv JOIN resumes r ON r.id = rv.resume_id AND r.user_id = rv.user_id "
            + "WHERE rv.id = #{id} AND rv.user_id = #{userId} AND rv.archived_at IS NULL "
            + "AND r.deleted_at IS NULL LIMIT 1")
    ResumeVersionEntity findActiveVersion(@Param("userId") long userId, @Param("id") long id);

    /** 历史报告/投递展示用：带出简历名和简历删除状态。 */
    @Select("SELECT rv.id AS versionId, rv.resume_id AS resumeId, rv.name AS versionName, "
            + "r.name AS resumeName, r.deleted_at AS resumeDeletedAt "
            + "FROM resume_versions rv JOIN resumes r ON r.id = rv.resume_id AND r.user_id = rv.user_id "
            + "WHERE rv.id = #{id} AND rv.user_id = #{userId} AND rv.archived_at IS NULL LIMIT 1")
    ResumeVersionContext findVersionContext(@Param("userId") long userId, @Param("id") long id);

    @Select("SELECT " + VERSION_COLUMNS + "FROM resume_versions WHERE user_id = #{userId} "
            + "AND resume_id = #{resumeId} AND is_default = 1 AND archived_at IS NULL LIMIT 1")
    ResumeVersionEntity findDefaultVersion(@Param("userId") long userId, @Param("resumeId") long resumeId);

    @Select("SELECT COUNT(*) FROM resume_versions WHERE user_id = #{userId} AND resume_id = #{resumeId} "
            + "AND archived_at IS NULL")
    int countVersions(@Param("userId") long userId, @Param("resumeId") long resumeId);

    /** 有效能力条目数，用于今日页新手引导和「我的」计数。 */
    @Select("SELECT COUNT(*) FROM resume_items WHERE user_id = #{userId} AND deleted_at IS NULL")
    int countItems(@Param("userId") long userId);

    /** 版本名在同一份简历内唯一，用于提前给出 40902，而不是依赖数据库异常。 */
    @Select("SELECT COUNT(*) FROM resume_versions WHERE user_id = #{userId} "
            + "AND resume_id = #{resumeId} AND name = #{name}")
    int countVersionsByName(@Param("userId") long userId, @Param("resumeId") long resumeId,
            @Param("name") String name);

    /**
     * 生成新版本名时要避开所有历史版本名，而不只是未归档版本。
     * 归档逻辑虽然会把名称改成 archived-{id}，但历史数据/手工数据不一定遵守；
     * 这里按全量名称判断，避免再次撞上 uk_resume_name(resume_id, name)。
     */
    @Select("SELECT name FROM resume_versions WHERE user_id = #{userId} AND resume_id = #{resumeId}")
    List<String> listVersionNames(@Param("userId") long userId, @Param("resumeId") long resumeId);

    @Update("UPDATE resume_versions SET is_default = 0 WHERE user_id = #{userId} "
            + "AND resume_id = #{resumeId} AND is_default = 1")
    int clearDefault(@Param("userId") long userId, @Param("resumeId") long resumeId);

    @Update("UPDATE resume_versions SET is_default = 1 WHERE id = #{versionId} "
            + "AND user_id = #{userId} AND resume_id = #{resumeId} AND archived_at IS NULL")
    int markVersionDefault(@Param("userId") long userId, @Param("resumeId") long resumeId,
            @Param("versionId") long versionId);

    @Update("UPDATE resume_versions SET item_snapshot = #{itemSnapshot} WHERE id = #{versionId} "
            + "AND user_id = #{userId} AND archived_at IS NULL")
    int updateVersionSnapshot(@Param("userId") long userId, @Param("versionId") long versionId,
            @Param("itemSnapshot") String itemSnapshot);

    /** 删除版本用归档实现：历史报告仍能按 id 读取，版本列表不再展示。 */
    @Update("UPDATE resume_versions SET archived_at = CURRENT_TIMESTAMP(3), is_default = 0, "
            + "name = CONCAT('archived-', id) WHERE id = #{versionId} AND user_id = #{userId} "
            + "AND archived_at IS NULL AND is_default = 0")
    int archiveVersion(@Param("userId") long userId, @Param("versionId") long versionId);

    @Insert("INSERT INTO resume_versions (user_id, resume_id, name, item_snapshot, is_default) "
            + "VALUES (#{userId}, #{resumeId}, #{name}, #{itemSnapshot}, #{isDefault})")
    @Options(useGeneratedKeys = true, keyProperty = "id", keyColumn = "id")
    int insertVersion(ResumeVersionEntity version);
}
