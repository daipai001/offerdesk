package com.offerdesk.module.user.resume.mapper;

import com.offerdesk.module.user.resume.domain.entity.ResumeOptimizationEntity;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/**
 * 岗位定制优化 Mapper。建议生成是同步的，接受后只更新任务状态并指向新版本。
 */
@Mapper
public interface ResumeOptimizationMapper {

    String COLUMNS = "id, user_id, job_id, report_id, source_resume_version_id, "
            + "target_resume_version_id, status, progress, summary, suggestions, "
            + "selected_suggestion_ids, input_snapshot, engine, engine_version, error_code, "
            + "created_at, accepted_at ";

    @Insert("INSERT INTO resume_optimizations (user_id, job_id, report_id, source_resume_version_id, "
            + "status, progress, summary, suggestions, input_snapshot, engine, engine_version) VALUES "
            + "(#{userId}, #{jobId}, #{reportId}, #{sourceResumeVersionId}, 'READY', 100, #{summary}, "
            + "#{suggestions}, #{inputSnapshot}, #{engine}, #{engineVersion})")
    @Options(useGeneratedKeys = true, keyProperty = "id", keyColumn = "id")
    int insert(ResumeOptimizationEntity entity);

    @Select("SELECT " + COLUMNS + "FROM resume_optimizations WHERE id = #{id} AND user_id = #{userId} "
            + "LIMIT 1")
    ResumeOptimizationEntity findById(@Param("userId") long userId, @Param("id") long id);

    @Update("UPDATE resume_optimizations SET status = 'ACCEPTED', target_resume_version_id = #{targetVersionId}, "
            + "selected_suggestion_ids = #{selectedIds}, accepted_at = CURRENT_TIMESTAMP(3) "
            + "WHERE id = #{id} AND user_id = #{userId} AND status = 'READY'")
    int markAccepted(@Param("userId") long userId, @Param("id") long id,
            @Param("targetVersionId") long targetVersionId, @Param("selectedIds") String selectedIds);
}
