package com.offerdesk.mapper;

import com.offerdesk.entity.ResumeItemEntity;
import com.offerdesk.entity.ResumeVersionEntity;
import java.util.List;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/**
 * 能力条目与简历版本的 MyBatis Mapper。
 * 条目删除使用 deleted_at 软删，历史快照保存在 resume_versions.item_snapshot。
 */
@Mapper
public interface ResumeMapper {

    String ITEM_COLUMNS = "id, user_id, category, title, content, metrics, skill_tags, raw_tags, "
            + "version, created_at, updated_at, deleted_at ";

    @Select("SELECT " + ITEM_COLUMNS + "FROM resume_items WHERE user_id = #{userId} "
            + "AND deleted_at IS NULL ORDER BY created_at DESC, id DESC")
    List<ResumeItemEntity> listItems(@Param("userId") long userId);

    @Select("SELECT " + ITEM_COLUMNS + "FROM resume_items WHERE id = #{id} AND user_id = #{userId} "
            + "AND deleted_at IS NULL LIMIT 1")
    ResumeItemEntity findItem(@Param("userId") long userId, @Param("id") long id);

    @Insert("INSERT INTO resume_items (user_id, category, title, content, metrics, skill_tags, raw_tags, version) "
            + "VALUES (#{userId}, #{category}, #{title}, #{content}, #{metrics}, #{skillTags}, #{rawTags}, 1)")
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

    /**
     * 按别名查标准技能名。规则表为空或没有命中时，Service 会退回用户原始标签。
     */
    @Select("SELECT canonical_skill FROM skill_alias_rules WHERE normalized_alias = #{normalizedAlias} "
            + "AND enabled = 1 ORDER BY version_no DESC LIMIT 1")
    String findCanonicalSkill(@Param("normalizedAlias") String normalizedAlias);

    String VERSION_COLUMNS = "id, user_id, name, item_snapshot, is_default, created_at ";

    @Select("SELECT " + VERSION_COLUMNS + "FROM resume_versions WHERE user_id = #{userId} "
            + "ORDER BY created_at DESC, id DESC")
    List<ResumeVersionEntity> listVersions(@Param("userId") long userId);

    @Select("SELECT " + VERSION_COLUMNS + "FROM resume_versions WHERE id = #{id} AND user_id = #{userId} "
            + "LIMIT 1")
    ResumeVersionEntity findVersion(@Param("userId") long userId, @Param("id") long id);

    @Select("SELECT " + VERSION_COLUMNS + "FROM resume_versions WHERE user_id = #{userId} "
            + "AND is_default = 1 LIMIT 1")
    ResumeVersionEntity findDefaultVersion(@Param("userId") long userId);

    @Select("SELECT COUNT(*) FROM resume_versions WHERE user_id = #{userId}")
    int countVersions(@Param("userId") long userId);

    /** 有效能力条目数，用于今日页新手引导和「我的」计数。 */
    @Select("SELECT COUNT(*) FROM resume_items WHERE user_id = #{userId} AND deleted_at IS NULL")
    int countItems(@Param("userId") long userId);

    /** 版本名在用户内唯一，用于提前给出 40902，而不是依赖数据库异常。 */
    @Select("SELECT COUNT(*) FROM resume_versions WHERE user_id = #{userId} AND name = #{name}")
    int countVersionsByName(@Param("userId") long userId, @Param("name") String name);

    @Update("UPDATE resume_versions SET is_default = 0 WHERE user_id = #{userId} AND is_default = 1")
    int clearDefault(@Param("userId") long userId);

    @Insert("INSERT INTO resume_versions (user_id, name, item_snapshot, is_default) "
            + "VALUES (#{userId}, #{name}, #{itemSnapshot}, #{isDefault})")
    @Options(useGeneratedKeys = true, keyProperty = "id", keyColumn = "id")
    int insertVersion(ResumeVersionEntity version);
}
