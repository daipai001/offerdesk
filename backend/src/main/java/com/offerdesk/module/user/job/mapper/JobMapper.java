package com.offerdesk.module.user.job.mapper;

import com.offerdesk.module.user.job.domain.entity.JobEntity;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
/**
 * 岗位与岗位来源的 MyBatis Mapper。
 */
@Mapper
public interface JobMapper {

    /** 新建岗位直接进入「暂存」，不再有独立的待评估状态。 */
    @Insert("INSERT INTO jobs (user_id, company, title, channel, source_url, jd_raw, decision, stash_at, "
            + "parse_status, dedupe_hash, version) VALUES (#{userId}, #{company}, #{title}, #{channel}, "
            + "#{sourceUrl}, #{jdRaw}, 'STASHED', CURRENT_TIMESTAMP(3), 'PENDING', #{dedupeHash}, 1)")
    @Options(useGeneratedKeys = true, keyProperty = "id", keyColumn = "id")
    int insert(JobEntity job);

    @Insert("INSERT INTO job_sources (user_id, job_id, source_type, source_url, raw_text, content_hash, "
            + "captured_at, is_primary) VALUES (#{userId}, #{jobId}, #{sourceType}, #{sourceUrl}, #{rawText}, "
            + "#{contentHash}, CURRENT_TIMESTAMP(3), 1)")
    int insertSource(@Param("userId") long userId, @Param("jobId") long jobId,
            @Param("sourceType") String sourceType, @Param("sourceUrl") String sourceUrl,
            @Param("rawText") String rawText, @Param("contentHash") String contentHash);

    @Select("SELECT created_at FROM jobs WHERE id = #{id}")
    LocalDateTime findCreatedAt(@Param("id") long id);

    /** 未删除的岗位总数。 */
    @Select("SELECT COUNT(*) FROM jobs WHERE user_id = #{userId} AND deleted_at IS NULL")
    long countAll(@Param("userId") long userId);

    /** 按决策状态计数，例如 STASHED 用于看板的暂存岗位。 */
    @Select("SELECT COUNT(*) FROM jobs WHERE user_id = #{userId} AND decision = #{decision} "
            + "AND deleted_at IS NULL")
    long countByDecision(@Param("userId") long userId, @Param("decision") String decision);

    String DETAIL_COLUMNS = "j.id, j.user_id, j.company, j.title, j.city, j.salary_range, j.deadline, "
            + "j.job_family, j.parse_status, j.parse_engine, j.avg_confidence, j.parse_progress, j.decision, "
            + "j.decision_note, j.stash_at, j.jd_raw, j.version, "
            + "(SELECT r.score FROM match_reports r WHERE r.job_id = j.id AND r.user_id = j.user_id "
            + "ORDER BY r.created_at DESC LIMIT 1) AS match_score, "
            + "(SELECT a.id FROM applications a WHERE a.job_id = j.id AND a.user_id = j.user_id LIMIT 1) "
            + "AS application_id, j.created_at, j.updated_at ";

    @Select("SELECT " + DETAIL_COLUMNS + "FROM jobs j WHERE j.id = #{jobId} AND j.user_id = #{userId} "
            + "AND j.deleted_at IS NULL LIMIT 1")
    JobEntity findById(@Param("userId") long userId, @Param("jobId") long jobId);

    @Select("SELECT id FROM job_sources WHERE user_id = #{userId} AND job_id = #{jobId} "
            + "AND is_primary = 1 ORDER BY id DESC LIMIT 1")
    Long findPrimarySourceId(@Param("userId") long userId, @Param("jobId") long jobId);

    @Update("UPDATE jobs SET company = #{company}, title = #{title}, city = #{city}, "
            + "salary_range = #{salaryRange}, deadline = #{deadline}, job_family = #{jobFamily}, "
            + "parse_status = 'PARSED', parse_engine = #{engine}, avg_confidence = #{avgConfidence}, "
            + "parse_progress = 100, version = version + 1, updated_at = CURRENT_TIMESTAMP(3) "
            + "WHERE id = #{jobId} AND user_id = #{userId} AND deleted_at IS NULL")
    int updateParsedFields(@Param("userId") long userId, @Param("jobId") long jobId,
            @Param("company") String company, @Param("title") String title, @Param("city") String city,
            @Param("salaryRange") String salaryRange, @Param("deadline") LocalDateTime deadline,
            @Param("jobFamily") String jobFamily, @Param("engine") String engine,
            @Param("avgConfidence") BigDecimal avgConfidence);

    @Update("UPDATE jobs SET parse_status = 'FAILED', parse_engine = #{engine}, parse_progress = 0, "
            + "avg_confidence = NULL, version = version + 1, updated_at = CURRENT_TIMESTAMP(3) "
            + "WHERE id = #{jobId} AND user_id = #{userId} AND deleted_at IS NULL")
    int markParseFailed(@Param("userId") long userId, @Param("jobId") long jobId,
            @Param("engine") String engine);

    /**
     * 自动重试候选：已失败、未删除、距上次失败超过一定时间，
     * 且解析尝试次数（analyzer_logs 行数）还没到上限的岗位。
     *
     * <p>用 analyzer_logs 的尝试次数做上限判定，不额外加计数列：
     * 每次尝试都会写一行日志，失败也写，因此次数天然单调递增。
     */
    @Select("SELECT j.id, j.user_id FROM jobs j "
            + "WHERE j.parse_status = 'FAILED' AND j.deleted_at IS NULL "
            + "AND j.updated_at < #{before} "
            + "AND (SELECT COUNT(*) FROM analyzer_logs a WHERE a.target_type = 'JOB' "
            + "AND a.target_id = j.id AND a.user_id = j.user_id) < #{maxAttempts} "
            + "ORDER BY j.updated_at LIMIT #{limit}")
    List<JobEntity> listParseRetryCandidates(@Param("before") LocalDateTime before,
            @Param("maxAttempts") int maxAttempts, @Param("limit") int limit);

    @Update("<script>UPDATE jobs <set>"
            + "<if test='company != null'>company = #{company}, </if>"
            + "<if test='title != null'>title = #{title}, </if>"
            + "<if test='city != null'>city = #{city}, </if>"
            + "<if test='salaryRange != null'>salary_range = #{salaryRange}, </if>"
            + "<if test='deadline != null'>deadline = #{deadline}, </if>"
            + "<if test='jobFamily != null'>job_family = #{jobFamily}, </if>"
            + "version = version + 1, updated_at = CURRENT_TIMESTAMP(3)"
            + "</set> WHERE id = #{jobId} AND user_id = #{userId} AND version = #{version} "
            + "AND deleted_at IS NULL</script>")
    int updateManualFields(@Param("userId") long userId, @Param("jobId") long jobId,
            @Param("company") String company, @Param("title") String title, @Param("city") String city,
            @Param("salaryRange") String salaryRange, @Param("deadline") LocalDateTime deadline,
            @Param("jobFamily") String jobFamily, @Param("version") int version);

    @Update("UPDATE jobs SET version = version + 1, updated_at = CURRENT_TIMESTAMP(3) "
            + "WHERE id = #{jobId} AND user_id = #{userId} AND version = #{version} AND deleted_at IS NULL")
    int touchVersion(@Param("userId") long userId, @Param("jobId") long jobId,
            @Param("version") int version);

    @Update("UPDATE jobs SET jd_raw = #{jdRaw}, source_url = #{sourceUrl}, dedupe_hash = #{dedupeHash}, "
            + "version = version + 1, updated_at = CURRENT_TIMESTAMP(3) "
            + "WHERE id = #{jobId} AND user_id = #{userId} AND deleted_at IS NULL")
    int updateJdRaw(@Param("userId") long userId, @Param("jobId") long jobId,
            @Param("jdRaw") String jdRaw, @Param("sourceUrl") String sourceUrl,
            @Param("dedupeHash") String dedupeHash);

    /** 删除岗位：软删，保留历史报告和投递引用。 */
    @Update("UPDATE jobs SET deleted_at = CURRENT_TIMESTAMP(3), version = version + 1 "
            + "WHERE id = #{jobId} AND user_id = #{userId} AND deleted_at IS NULL")
    int softDelete(@Param("userId") long userId, @Param("jobId") long jobId);

    @Update("UPDATE jobs SET decision = 'APPLIED', archive_reason = NULL, archived_at = NULL, "
            + "version = version + 1, updated_at = CURRENT_TIMESTAMP(3) "
            + "WHERE id = #{jobId} AND user_id = #{userId} AND deleted_at IS NULL")
    int markApplied(@Param("userId") long userId, @Param("jobId") long jobId);

    /** 岗位是否还有进行中的投递，用于阻止放弃 / 暂存已投递的岗位。 */
    @Select("SELECT COUNT(*) FROM applications WHERE job_id = #{jobId} AND user_id = #{userId} "
            + "AND current_status IN ('APPLIED','VIEWED','ASSESSMENT','TECH1','TECH2','HR','OFFER','NO_RESPONSE')")
    long countApplications(@Param("userId") long userId, @Param("jobId") long jobId);

    /** 暂存是默认状态，重复暂存只更新备注，保持幂等。 */
    @Update("UPDATE jobs SET decision = 'STASHED', stash_at = CURRENT_TIMESTAMP(3), "
            + "decision_note = #{note}, archive_reason = NULL, archived_at = NULL, "
            + "version = version + 1, updated_at = CURRENT_TIMESTAMP(3) "
            + "WHERE id = #{jobId} AND user_id = #{userId} AND deleted_at IS NULL "
            + "AND decision = 'STASHED'")
    int markStashed(@Param("userId") long userId, @Param("jobId") long jobId, @Param("note") String note);

    /**
     * 从已投 / 放弃切回暂存。调用前必须确认没有进行中的投递，
     * 否则会出现岗位已暂存但投递仍活跃的中间状态。
     */
    @Update("UPDATE jobs SET decision = 'STASHED', stash_at = CURRENT_TIMESTAMP(3), "
            + "decision_note = #{note}, archive_reason = NULL, archived_at = NULL, "
            + "version = version + 1, updated_at = CURRENT_TIMESTAMP(3) "
            + "WHERE id = #{jobId} AND user_id = #{userId} AND deleted_at IS NULL "
            + "AND decision IN ('APPLIED','ABANDONED')")
    int markStashedFromDecision(@Param("userId") long userId, @Param("jobId") long jobId,
            @Param("note") String note);

    @Update("UPDATE jobs SET decision = 'ABANDONED', archive_reason = #{reason}, "
            + "decision_note = #{note}, archived_at = CURRENT_TIMESTAMP(3), version = version + 1, "
            + "updated_at = CURRENT_TIMESTAMP(3) WHERE id = #{jobId} AND user_id = #{userId} "
            + "AND deleted_at IS NULL AND decision <> 'ABANDONED' "
            + "AND NOT EXISTS (SELECT 1 FROM applications a WHERE a.job_id = jobs.id "
            + "AND a.user_id = jobs.user_id AND a.current_status IN "
            + "('APPLIED','VIEWED','ASSESSMENT','TECH1','TECH2','HR','OFFER','NO_RESPONSE'))")
    int markAbandoned(@Param("userId") long userId, @Param("jobId") long jobId,
            @Param("reason") String reason, @Param("note") String note);

    @Select("SELECT id FROM jobs WHERE user_id = #{userId} AND dedupe_hash = #{dedupeHash} "
            + "AND deleted_at IS NULL ORDER BY id DESC LIMIT 1")
    Long findDuplicateId(@Param("userId") long userId, @Param("dedupeHash") String dedupeHash);

    @Select("SELECT id, company, title, city FROM jobs WHERE user_id = #{userId} "
            + "AND deleted_at IS NULL ORDER BY id DESC LIMIT #{limit}")
    List<JobEntity> listDedupeCandidates(@Param("userId") long userId, @Param("limit") int limit);

    @Select("<script>"
            + "SELECT j.id, j.company, j.title, j.city, j.salary_range, j.parse_status, j.decision, "
            + "(SELECT r.score FROM match_reports r WHERE r.job_id = j.id AND r.user_id = j.user_id "
            + "ORDER BY r.created_at DESC LIMIT 1) AS match_score, "
            + "(SELECT a.id FROM applications a WHERE a.job_id = j.id AND a.user_id = j.user_id LIMIT 1) "
            + "AS application_id, j.created_at, j.updated_at "
            + "FROM jobs j WHERE j.user_id = #{userId} AND j.deleted_at IS NULL "
            + "<if test='q != null and q != \"\"'>"
            + "AND (j.title LIKE CONCAT('%', #{q}, '%') OR j.company LIKE CONCAT('%', #{q}, '%')) "
            + "</if>"
            + "<if test='parseStatus != null and parseStatus != \"\"'>AND j.parse_status = #{parseStatus} </if>"
            + "<if test='decision != null and decision != \"\"'>AND j.decision = #{decision} </if>"
            + "<if test='jobFamily != null and jobFamily != \"\"'>AND j.job_family = #{jobFamily} </if>"
            + "<if test='archived != null and archived'>AND j.archived_at IS NOT NULL </if>"
            + "<if test='archived != null and archived == false'>AND j.archived_at IS NULL </if>"
            + "<if test='hasApplication != null and hasApplication'>"
            + "AND EXISTS (SELECT 1 FROM applications a WHERE a.job_id = j.id AND a.user_id = j.user_id) "
            + "</if>"
            + "<if test='hasApplication != null and hasApplication == false'>"
            + "AND NOT EXISTS (SELECT 1 FROM applications a WHERE a.job_id = j.id AND a.user_id = j.user_id) "
            + "</if>"
            + "<if test='cursorCreatedAt != null'>"
            + "AND (j.created_at &lt; #{cursorCreatedAt} OR (j.created_at = #{cursorCreatedAt} "
            + "AND j.id &lt; #{cursorId})) "
            + "</if>"
            + "ORDER BY j.created_at DESC, j.id DESC LIMIT #{limit}"
            + "</script>")
    List<JobEntity> list(@Param("userId") long userId, @Param("q") String q,
            @Param("parseStatus") String parseStatus, @Param("decision") String decision,
            @Param("hasApplication") Boolean hasApplication, @Param("archived") Boolean archived,
            @Param("jobFamily") String jobFamily, @Param("cursorCreatedAt") LocalDateTime cursorCreatedAt,
            @Param("cursorId") Long cursorId, @Param("limit") int limit);

    /**
     * 三级岗位选择器：先取当前用户未删除的岗位，再在服务端按职业大类/方向过滤。
     * 不返回 JD 原文，只返回选择岗位需要的摘要与最近一次匹配分数。
     */
    @Select("<script>"
            + "SELECT j.id, j.company, j.title, j.city, j.salary_range, j.job_family, "
            + "j.parse_status, j.decision, "
            + "(SELECT r.score FROM match_reports r WHERE r.job_id = j.id AND r.user_id = j.user_id "
            + "ORDER BY r.created_at DESC LIMIT 1) AS match_score, j.updated_at "
            + "FROM jobs j WHERE j.user_id = #{userId} AND j.deleted_at IS NULL "
            + "<if test='q != null and q != \"\"'>"
            + "AND (j.title LIKE CONCAT('%', #{q}, '%') OR j.company LIKE CONCAT('%', #{q}, '%')) "
            + "</if>"
            + "ORDER BY j.updated_at DESC, j.id DESC LIMIT #{limit}"
            + "</script>")
    List<JobEntity> listForCareerPicker(@Param("userId") long userId,
            @Param("q") String q, @Param("limit") int limit);
}
