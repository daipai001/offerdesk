package com.offerdesk.module.user.match.mapper;

import com.offerdesk.module.user.match.domain.entity.MatchReportEntity;
import java.util.List;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/**
 * 匹配报告 Mapper。报告默认是只读快照，只有插入和查询；唯一的更新入口是
 * 用户人工修正单条要求的判定并重新计分。
 * 查询时带出简历名和版本名，历史报告在简历软删后仍然能说明“来自哪份简历”。
 */
@Mapper
public interface MatchReportMapper {

    String COLUMNS = "r.id, r.user_id, r.job_id, r.resume_version_id, r.score, r.raw_score, r.capped, "
            + "r.cap_score, r.cap_reason, r.coverage_weighted, r.coverage_total, r.coverage_ratio, "
            + "r.gate_score, r.items, r.gaps, r.input_snapshot, r.engine, r.engine_version, r.review_status, "
            + "r.version, r.created_at, rv.resume_id AS resume_id, rv.name AS resume_version_name, "
            + "rs.name AS resume_name, rs.deleted_at AS resume_deleted_at ";

    String FROM = "FROM match_reports r "
            + "LEFT JOIN resume_versions rv ON rv.id = r.resume_version_id AND rv.user_id = r.user_id "
            + "LEFT JOIN resumes rs ON rs.id = rv.resume_id AND rs.user_id = rv.user_id ";

    @Insert("INSERT INTO match_reports (user_id, job_id, resume_version_id, score, raw_score, capped, "
            + "cap_score, cap_reason, coverage_weighted, coverage_total, coverage_ratio, gate_score, "
            + "items, gaps, input_snapshot, engine, engine_version, review_status) VALUES "
            + "(#{userId}, #{jobId}, #{resumeVersionId}, #{score}, #{rawScore}, #{capped}, #{capScore}, "
            + "#{capReason}, #{coverageWeighted}, #{coverageTotal}, #{coverageRatio}, #{gateScore}, "
            + "#{items}, #{gaps}, #{inputSnapshot}, #{engine}, #{engineVersion}, #{reviewStatus})")
    @Options(useGeneratedKeys = true, keyProperty = "id", keyColumn = "id")
    int insert(MatchReportEntity report);

    @Select("SELECT " + COLUMNS + FROM + "WHERE r.id = #{id} AND r.user_id = #{userId} LIMIT 1")
    MatchReportEntity findById(@Param("userId") long userId, @Param("id") long id);

    @Select("SELECT " + COLUMNS + FROM + "WHERE r.job_id = #{jobId} AND r.user_id = #{userId} "
            + "ORDER BY r.created_at DESC, r.id DESC LIMIT #{limit}")
    List<MatchReportEntity> listByJob(@Param("userId") long userId, @Param("jobId") long jobId,
            @Param("limit") int limit);

    @Select("SELECT " + COLUMNS + FROM + "WHERE r.job_id = #{jobId} AND r.user_id = #{userId} "
            + "ORDER BY r.created_at DESC, r.id DESC LIMIT 1")
    MatchReportEntity findLatestByJob(@Param("userId") long userId, @Param("jobId") long jobId);

    /** 岗位定制优化使用：指定岗位与来源简历版本的最新报告。 */
    @Select("SELECT " + COLUMNS + FROM + "WHERE r.job_id = #{jobId} AND r.user_id = #{userId} "
            + "AND r.resume_version_id = #{resumeVersionId} ORDER BY r.created_at DESC, r.id DESC LIMIT 1")
    MatchReportEntity findLatestByJobAndVersion(@Param("userId") long userId, @Param("jobId") long jobId,
            @Param("resumeVersionId") long resumeVersionId);

    /** 用户人工修正要求判定后，更新条目、缺口和重新计算出的分数。 */
    @Update("UPDATE match_reports SET items = #{items}, gaps = #{gaps}, score = #{score}, "
            + "raw_score = #{rawScore}, capped = #{capped}, cap_score = #{capScore}, cap_reason = #{capReason}, "
            + "coverage_weighted = #{coverageWeighted}, coverage_total = #{coverageTotal}, "
            + "coverage_ratio = #{coverageRatio}, gate_score = #{gateScore}, "
            + "input_snapshot = #{inputSnapshot}, "
            + "version = version + 1 WHERE id = #{id} AND user_id = #{userId} AND version = #{version}")
    int updateManualJudgement(MatchReportEntity report);
}
