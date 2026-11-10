package com.offerdesk.module.user.job.mapper;

import com.offerdesk.module.user.job.domain.entity.RequirementEntity;
import java.util.List;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
/**
 * 岗位要求项的 MyBatis Mapper。
 */
@Mapper
public interface RequirementMapper {

    String COLUMNS = "id, user_id, job_id, source_id, content, req_type, weight, confidence, "
            + "source_start, source_end, sort_no ";

    @Select("SELECT " + COLUMNS + "FROM job_requirements WHERE user_id = #{userId} AND job_id = #{jobId} "
            + "ORDER BY sort_no ASC, id ASC")
    List<RequirementEntity> listByJob(@Param("userId") long userId, @Param("jobId") long jobId);

    @Select("SELECT " + COLUMNS + "FROM job_requirements WHERE id = #{id} AND user_id = #{userId} "
            + "AND job_id = #{jobId} LIMIT 1")
    RequirementEntity findById(@Param("userId") long userId, @Param("jobId") long jobId,
            @Param("id") long id);

    @Delete("DELETE FROM job_requirements WHERE user_id = #{userId} AND job_id = #{jobId}")
    int deleteByJob(@Param("userId") long userId, @Param("jobId") long jobId);

    @Delete("DELETE FROM job_requirements WHERE id = #{id} AND user_id = #{userId} AND job_id = #{jobId}")
    int deleteById(@Param("userId") long userId, @Param("jobId") long jobId, @Param("id") long id);

    /** 人工修改内容时同步重算类型和权重，避免匹配报告继续使用旧标签。 */
    @Update("UPDATE job_requirements SET content = #{content}, req_type = #{reqType}, "
            + "weight = #{weight}, updated_at = CURRENT_TIMESTAMP(3) "
            + "WHERE id = #{id} AND user_id = #{userId} AND job_id = #{jobId}")
    int updateContentAndMeta(@Param("userId") long userId, @Param("jobId") long jobId,
            @Param("id") long id, @Param("content") String content,
            @Param("reqType") String reqType, @Param("weight") int weight);

    @Select("SELECT COALESCE(MAX(sort_no), 0) FROM job_requirements "
            + "WHERE user_id = #{userId} AND job_id = #{jobId}")
    int maxSortNo(@Param("userId") long userId, @Param("jobId") long jobId);

    @Select("SELECT COUNT(*) FROM job_requirements WHERE user_id = #{userId} AND job_id = #{jobId}")
    int countByJob(@Param("userId") long userId, @Param("jobId") long jobId);

    @Insert("INSERT INTO job_requirements (user_id, job_id, source_id, content, req_type, weight, "
            + "confidence, source_start, source_end, sort_no) VALUES (#{userId}, #{jobId}, #{sourceId}, "
            + "#{content}, #{reqType}, #{weight}, #{confidence}, #{sourceStart}, #{sourceEnd}, #{sortNo})")
    int insertOne(RequirementEntity requirement);

    @Insert("<script>"
            + "INSERT INTO job_requirements (user_id, job_id, source_id, content, req_type, weight, "
            + "confidence, source_start, source_end, sort_no) VALUES "
            + "<foreach collection='items' item='item' separator=','>"
            + "(#{item.userId}, #{item.jobId}, #{item.sourceId}, #{item.content}, #{item.reqType}, "
            + "#{item.weight}, #{item.confidence}, #{item.sourceStart}, #{item.sourceEnd}, #{item.sortNo})"
            + "</foreach>"
            + "</script>")
    int insertBatch(@Param("items") List<RequirementEntity> items);
}
