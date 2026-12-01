package com.offerdesk.module.user.export.mapper;

import com.offerdesk.module.user.export.domain.entity.ExportTaskEntity;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/**
 * 数据导出 Mapper：导出任务 CRUD + 各业务表只读快照。
 * 时间统一格式化为 UTC ISO 字符串，避免 JSON 导出出现时间戳数字。
 */
@Mapper
public interface ExportMapper {

    String COLUMNS = "id, user_id, scope, format, status, progress, file_key, row_count, error_type, "
            + "expires_at, created_at ";

    @Insert("INSERT INTO exports (user_id, scope, format, status, progress) "
            + "VALUES (#{userId}, #{scope}, #{format}, 'RUNNING', 0)")
    @Options(useGeneratedKeys = true, keyProperty = "id", keyColumn = "id")
    int insertTask(ExportTaskEntity task);

    @Update("UPDATE exports SET status = #{status}, progress = #{progress}, file_key = #{fileKey}, "
            + "row_count = #{rowCount}, error_type = #{errorType}, expires_at = #{expiresAt}, "
            + "updated_at = CURRENT_TIMESTAMP(3) WHERE id = #{id}")
    int updateTask(ExportTaskEntity task);

    @Select("SELECT " + COLUMNS + "FROM exports WHERE id = #{id} AND user_id = #{userId} LIMIT 1")
    ExportTaskEntity findById(@Param("userId") long userId, @Param("id") long id);

    @Select("SELECT " + COLUMNS + "FROM exports WHERE user_id = #{userId} ORDER BY id DESC LIMIT #{limit}")
    List<ExportTaskEntity> listByUser(@Param("userId") long userId, @Param("limit") int limit);

    /** 导出前先估算总行数，避免一次性把超大账号全部加载进内存。 */
    @Select("SELECT (SELECT COUNT(*) FROM jobs WHERE user_id = #{userId} AND deleted_at IS NULL) "
            + "+ (SELECT COUNT(*) FROM job_requirements WHERE user_id = #{userId}) "
            + "+ (SELECT COUNT(*) FROM job_sources WHERE user_id = #{userId}) "
            + "+ (SELECT COUNT(*) FROM applications WHERE user_id = #{userId}) "
            + "+ (SELECT COUNT(*) FROM application_events WHERE user_id = #{userId}) "
            + "+ (SELECT COUNT(*) FROM interviews WHERE user_id = #{userId}) "
            + "+ (SELECT COUNT(*) FROM follow_up_tasks WHERE user_id = #{userId}) "
            + "+ (SELECT COUNT(*) FROM resumes WHERE user_id = #{userId}) "
            + "+ (SELECT COUNT(*) FROM resume_versions WHERE user_id = #{userId}) "
            + "+ (SELECT COUNT(*) FROM resume_items WHERE user_id = #{userId}) "
            + "+ (SELECT COUNT(*) FROM resume_imports WHERE user_id = #{userId} AND deleted_at IS NULL) "
            + "+ (SELECT COUNT(*) FROM resume_optimizations WHERE user_id = #{userId}) "
            + "+ (SELECT COUNT(*) FROM match_reports WHERE user_id = #{userId}) "
            + "+ (SELECT COUNT(*) FROM ai_analyses WHERE user_id = #{userId}) "
            + "+ (SELECT COUNT(*) FROM reviews WHERE user_id = #{userId}) "
            + "+ (SELECT COUNT(*) FROM career_events WHERE user_id = #{userId}) "
            + "+ (SELECT COUNT(*) FROM career_direction_feedback WHERE user_id = #{userId}) "
            + "+ (SELECT COUNT(*) FROM user_capability_evidence WHERE user_id = #{userId}) "
            + "+ (SELECT COUNT(*) FROM user_capability_overrides WHERE user_id = #{userId}) "
            + "+ (SELECT COUNT(*) FROM job_capability_extractions WHERE user_id = #{userId})")
    long countExportRows(@Param("userId") long userId);

    @Select("SELECT id, nickname, avatar_url, city, status, agreement_version, "
            + "DATE_FORMAT(created_at, '%Y-%m-%dT%H:%i:%sZ') AS created_at FROM users WHERE id = #{userId}")
    Map<String, Object> findUser(@Param("userId") long userId);

    @Select("SELECT id, company, title, city, salary_range, DATE_FORMAT(deadline, '%Y-%m-%d') AS deadline, "
            + "job_family, parse_status, avg_confidence, decision, decision_note, jd_raw, version, "
            + "(SELECT r.score FROM match_reports r WHERE r.job_id = j.id AND r.user_id = j.user_id "
            + "ORDER BY r.id DESC LIMIT 1) AS match_score, "
            + "DATE_FORMAT(created_at, '%Y-%m-%dT%H:%i:%sZ') AS created_at, "
            + "DATE_FORMAT(updated_at, '%Y-%m-%dT%H:%i:%sZ') AS updated_at "
            + "FROM jobs j WHERE user_id = #{userId} AND deleted_at IS NULL ORDER BY id")
    List<Map<String, Object>> listJobs(@Param("userId") long userId);

    @Select("SELECT id, name, is_current, DATE_FORMAT(created_at, '%Y-%m-%dT%H:%i:%sZ') AS created_at, "
            + "DATE_FORMAT(updated_at, '%Y-%m-%dT%H:%i:%sZ') AS updated_at, "
            + "DATE_FORMAT(deleted_at, '%Y-%m-%dT%H:%i:%sZ') AS deleted_at "
            + "FROM resumes WHERE user_id = #{userId} ORDER BY id")
    List<Map<String, Object>> listResumes(@Param("userId") long userId);

    @Select("SELECT id, job_id, content, req_type, weight, confidence, source_start, source_end, sort_no "
            + "FROM job_requirements WHERE user_id = #{userId} ORDER BY job_id, sort_no")
    List<Map<String, Object>> listRequirements(@Param("userId") long userId);

    @Select("SELECT id, job_id, resume_version_id, application_channel, current_status, drop_reason, "
            + "match_score, report_id, version, "
            + "DATE_FORMAT(applied_at, '%Y-%m-%dT%H:%i:%sZ') AS applied_at, "
            + "DATE_FORMAT(status_changed_at, '%Y-%m-%dT%H:%i:%sZ') AS status_changed_at, "
            + "DATE_FORMAT(created_at, '%Y-%m-%dT%H:%i:%sZ') AS created_at "
            + "FROM applications WHERE user_id = #{userId} ORDER BY id")
    List<Map<String, Object>> listApplications(@Param("userId") long userId);

    @Select("SELECT id, application_id, seq, event_type, from_status, to_status, actor, note, "
            + "DATE_FORMAT(occurred_at, '%Y-%m-%dT%H:%i:%sZ') AS occurred_at "
            + "FROM application_events WHERE user_id = #{userId} ORDER BY application_id, seq")
    List<Map<String, Object>> listEvents(@Param("userId") long userId);

    @Select("SELECT id, application_id, round, seq, result, note, "
            + "DATE_FORMAT(scheduled_at, '%Y-%m-%dT%H:%i:%sZ') AS scheduled_at, "
            + "DATE_FORMAT(completed_at, '%Y-%m-%dT%H:%i:%sZ') AS completed_at "
            + "FROM interviews WHERE user_id = #{userId} ORDER BY application_id, id")
    List<Map<String, Object>> listInterviews(@Param("userId") long userId);

    @Select("SELECT id, application_id, job_id, task_type, status, idempotency_key, "
            + "DATE_FORMAT(plan_at, '%Y-%m-%dT%H:%i:%sZ') AS plan_at, "
            + "DATE_FORMAT(done_at, '%Y-%m-%dT%H:%i:%sZ') AS done_at "
            + "FROM follow_up_tasks WHERE user_id = #{userId} ORDER BY id")
    List<Map<String, Object>> listTasks(@Param("userId") long userId);

    @Select("SELECT rv.id, rv.resume_id, rv.name, rv.is_default, rv.item_snapshot, "
            + "DATE_FORMAT(rv.created_at, '%Y-%m-%dT%H:%i:%sZ') AS created_at, "
            + "r.name AS resume_name, DATE_FORMAT(r.deleted_at, '%Y-%m-%dT%H:%i:%sZ') AS resume_deleted_at "
            + "FROM resume_versions rv LEFT JOIN resumes r ON r.id = rv.resume_id AND r.user_id = rv.user_id "
            + "WHERE rv.user_id = #{userId} ORDER BY rv.id")
    List<Map<String, Object>> listResumeVersions(@Param("userId") long userId);

    @Select("SELECT id, resume_id, category, title, content, metrics, skill_tags, raw_tags, version, "
            + "DATE_FORMAT(updated_at, '%Y-%m-%dT%H:%i:%sZ') AS updated_at, "
            + "DATE_FORMAT(deleted_at, '%Y-%m-%dT%H:%i:%sZ') AS deleted_at "
            + "FROM resume_items WHERE user_id = #{userId} ORDER BY id")
    List<Map<String, Object>> listResumeItems(@Param("userId") long userId);

    @Select("SELECT id, job_id, resume_version_id, score, raw_score, capped, cap_score, cap_reason, "
            + "coverage_weighted, coverage_total, coverage_ratio, gate_score, items, gaps, input_snapshot, "
            + "engine, engine_version, review_status, "
            + "DATE_FORMAT(created_at, '%Y-%m-%dT%H:%i:%sZ') AS created_at "
            + "FROM match_reports WHERE user_id = #{userId} ORDER BY id")
    List<Map<String, Object>> listMatchReports(@Param("userId") long userId);

    @Select("SELECT id, application_id, round, raw_text, summary, "
            + "DATE_FORMAT(created_at, '%Y-%m-%dT%H:%i:%sZ') AS created_at "
            + "FROM reviews WHERE user_id = #{userId} ORDER BY id")
    List<Map<String, Object>> listReviews(@Param("userId") long userId);

    @Select("SELECT * FROM user_profiles WHERE user_id = #{userId}")
    Map<String, Object> findProfile(@Param("userId") long userId);

    @Select("SELECT * FROM job_sources WHERE user_id = #{userId} ORDER BY id")
    List<Map<String, Object>> listJobSources(@Param("userId") long userId);

    @Select("SELECT * FROM ai_analyses WHERE user_id = #{userId} ORDER BY id")
    List<Map<String, Object>> listAiAnalyses(@Param("userId") long userId);

    @Select("SELECT * FROM resume_imports WHERE user_id = #{userId} AND deleted_at IS NULL ORDER BY id")
    List<Map<String, Object>> listResumeImports(@Param("userId") long userId);

    @Select("SELECT * FROM resume_optimizations WHERE user_id = #{userId} ORDER BY id")
    List<Map<String, Object>> listResumeOptimizations(@Param("userId") long userId);

    @Select("SELECT * FROM career_events WHERE user_id = #{userId} ORDER BY id")
    List<Map<String, Object>> listCareerEvents(@Param("userId") long userId);

    @Select("SELECT * FROM career_direction_feedback WHERE user_id = #{userId} ORDER BY id")
    List<Map<String, Object>> listCareerFeedback(@Param("userId") long userId);

    @Select("SELECT * FROM user_capability_snapshots WHERE user_id = #{userId}")
    List<Map<String, Object>> listCapabilitySnapshots(@Param("userId") long userId);

    @Select("SELECT * FROM user_capability_evidence WHERE user_id = #{userId} ORDER BY id")
    List<Map<String, Object>> listCapabilityEvidence(@Param("userId") long userId);

    @Select("SELECT * FROM user_capability_overrides WHERE user_id = #{userId} ORDER BY id")
    List<Map<String, Object>> listCapabilityOverrides(@Param("userId") long userId);

    @Select("SELECT * FROM job_capability_extractions WHERE user_id = #{userId} ORDER BY id")
    List<Map<String, Object>> listJobCapabilityExtractions(@Param("userId") long userId);

    @Select("SELECT * FROM notification_consents WHERE user_id = #{userId} ORDER BY id")
    List<Map<String, Object>> listNotificationConsents(@Param("userId") long userId);

    @Select("SELECT * FROM reminder_settings WHERE user_id = #{userId}")
    Map<String, Object> findReminderSettings(@Param("userId") long userId);

    /** 找出已过期但仍占用磁盘的导出文件。 */
    @Select("SELECT id, user_id, file_key FROM exports WHERE status IN ('DONE', 'DELIVERED') "
            + "AND expires_at IS NOT NULL AND expires_at <= #{now} AND file_key IS NOT NULL "
            + "ORDER BY id LIMIT #{limit}")
    List<ExportTaskEntity> listExpiredFiles(@Param("now") LocalDateTime now, @Param("limit") int limit);

    @Update("UPDATE exports SET status = 'EXPIRED', file_key = NULL, updated_at = CURRENT_TIMESTAMP(3) "
            + "WHERE id = #{id} AND file_key = #{fileKey}")
    int markExpired(@Param("id") long id, @Param("fileKey") String fileKey);

    /** 进程重启等原因导致长时间停在 RUNNING 的任务，标记为失败，避免前端一直轮询。 */
    @Update("UPDATE exports SET status = 'FAILED', progress = 0, error_type = 'STALE', "
            + "updated_at = CURRENT_TIMESTAMP(3) WHERE status = 'RUNNING' AND created_at < #{cutoff}")
    int markStaleRunningFailed(@Param("cutoff") LocalDateTime cutoff);
}
