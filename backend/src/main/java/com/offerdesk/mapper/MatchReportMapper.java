package com.offerdesk.mapper;

import com.offerdesk.entity.MatchReportEntity;
import java.util.List;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 匹配报告 Mapper。报告是只读快照，只有插入和查询，没有更新操作。
 */
@Mapper
public interface MatchReportMapper {

    String COLUMNS = "id, user_id, job_id, resume_version_id, score, raw_score, capped, cap_score, "
            + "cap_reason, coverage_weighted, coverage_total, coverage_ratio, gate_score, items, gaps, "
            + "input_snapshot, engine, engine_version, review_status, created_at ";

    @Insert("INSERT INTO match_reports (user_id, job_id, resume_version_id, score, raw_score, capped, "
            + "cap_score, cap_reason, coverage_weighted, coverage_total, coverage_ratio, gate_score, "
            + "items, gaps, input_snapshot, engine, engine_version, review_status) VALUES "
            + "(#{userId}, #{jobId}, #{resumeVersionId}, #{score}, #{rawScore}, #{capped}, #{capScore}, "
            + "#{capReason}, #{coverageWeighted}, #{coverageTotal}, #{coverageRatio}, #{gateScore}, "
            + "#{items}, #{gaps}, #{inputSnapshot}, #{engine}, #{engineVersion}, 'PENDING')")
    @Options(useGeneratedKeys = true, keyProperty = "id", keyColumn = "id")
    int insert(MatchReportEntity report);

    @Select("SELECT " + COLUMNS + "FROM match_reports WHERE id = #{id} AND user_id = #{userId} LIMIT 1")
    MatchReportEntity findById(@Param("userId") long userId, @Param("id") long id);

    @Select("SELECT " + COLUMNS + "FROM match_reports WHERE job_id = #{jobId} AND user_id = #{userId} "
            + "ORDER BY created_at DESC, id DESC LIMIT #{limit}")
    List<MatchReportEntity> listByJob(@Param("userId") long userId, @Param("jobId") long jobId,
            @Param("limit") int limit);

    @Select("SELECT " + COLUMNS + "FROM match_reports WHERE job_id = #{jobId} AND user_id = #{userId} "
            + "ORDER BY created_at DESC, id DESC LIMIT 1")
    MatchReportEntity findLatestByJob(@Param("userId") long userId, @Param("jobId") long jobId);

    /** 岗位定制优化使用：指定岗位与来源简历版本的最新报告。 */
    @Select("SELECT " + COLUMNS + "FROM match_reports WHERE job_id = #{jobId} AND user_id = #{userId} "
            + "AND resume_version_id = #{resumeVersionId} ORDER BY created_at DESC, id DESC LIMIT 1")
    MatchReportEntity findLatestByJobAndVersion(@Param("userId") long userId, @Param("jobId") long jobId,
            @Param("resumeVersionId") long resumeVersionId);
}
