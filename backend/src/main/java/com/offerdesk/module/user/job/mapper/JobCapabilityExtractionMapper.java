package com.offerdesk.module.user.job.mapper;

import com.offerdesk.module.user.job.domain.entity.JobCapabilityExtractionEntity;
import java.util.List;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/** 私人岗位能力抽取读写。 */
@Mapper
public interface JobCapabilityExtractionMapper {

    @Delete("DELETE FROM job_capability_extractions WHERE user_id = #{userId} AND job_id = #{jobId}")
    int deleteByJob(@Param("userId") long userId, @Param("jobId") long jobId);

    @Insert("<script>INSERT INTO job_capability_extractions "
            + "(user_id, job_id, requirement_id, capability_id, importance, confidence, source) VALUES "
            + "<foreach collection='items' item='item' separator=','>"
            + "(#{item.userId}, #{item.jobId}, #{item.requirementId}, #{item.capabilityId}, "
            + "#{item.importance}, #{item.confidence}, #{item.source})"
            + "</foreach></script>")
    int insertBatch(@Param("items") List<JobCapabilityExtractionEntity> items);

    @Select("SELECT e.id, e.user_id, e.job_id, e.requirement_id, e.capability_id, "
            + "c.code, c.name, e.importance, e.confidence, e.source, "
            + "r.content AS requirement_content "
            + "FROM job_capability_extractions e "
            + "JOIN capability_taxonomy c ON c.id = e.capability_id "
            + "LEFT JOIN job_requirements r ON r.id = e.requirement_id AND r.user_id = e.user_id "
            + "WHERE e.user_id = #{userId} AND e.job_id = #{jobId} "
            + "ORDER BY e.importance DESC, c.name ASC")
    List<JobCapabilityExtractionEntity> listByJob(@Param("userId") long userId,
            @Param("jobId") long jobId);

    @Select("SELECT COUNT(*) FROM job_capability_extractions WHERE user_id = #{userId}")
    int countByUser(@Param("userId") long userId);
}
