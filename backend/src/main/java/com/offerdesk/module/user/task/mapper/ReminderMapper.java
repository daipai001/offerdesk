package com.offerdesk.module.user.task.mapper;

import com.offerdesk.module.user.task.domain.entity.ReminderSettingsEntity;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/**
 * 提醒规则 Mapper。首次读取时按数据库默认值建一行。
 * 定时扫描所需的候选数据也放在这里，避免提醒引擎直接依赖各业务 Mapper。
 */
@Mapper
public interface ReminderMapper {

    String COLUMNS = "id, user_id, deadline_hours, silent_days, no_response_days, thanks_hours, "
            + "review_hour, daily_limit, quiet_start, quiet_end, wechat_enabled, created_at, updated_at ";

    @Select("SELECT " + COLUMNS + "FROM reminder_settings WHERE user_id = #{userId} LIMIT 1")
    ReminderSettingsEntity findByUser(@Param("userId") long userId);

    @Insert("INSERT INTO reminder_settings (user_id) VALUES (#{userId})")
    int insertDefault(@Param("userId") long userId);

    @Update("UPDATE reminder_settings SET deadline_hours = #{deadlineHours}, silent_days = #{silentDays}, "
            + "no_response_days = #{noResponseDays}, thanks_hours = #{thanksHours}, "
            + "review_hour = #{reviewHour}, daily_limit = #{dailyLimit}, quiet_start = #{quietStart}, "
            + "quiet_end = #{quietEnd}, wechat_enabled = #{wechatEnabled}, updated_at = CURRENT_TIMESTAMP(3) "
            + "WHERE user_id = #{userId}")
    int update(ReminderSettingsEntity settings);

    /** 单个正常用户的有效提醒规则；没有设置行时按 PRD 默认值补足。 */
    @Select("SELECT u.id AS user_id, "
            + "COALESCE(s.deadline_hours, 48) AS deadline_hours, "
            + "COALESCE(s.silent_days, 7) AS silent_days, "
            + "COALESCE(s.no_response_days, 21) AS no_response_days, "
            + "COALESCE(s.thanks_hours, 2) AS thanks_hours, "
            + "COALESCE(s.review_hour, 9) AS review_hour, "
            + "COALESCE(s.daily_limit, 2) AS daily_limit, "
            + "COALESCE(s.quiet_start, 22) AS quiet_start, "
            + "COALESCE(s.quiet_end, 8) AS quiet_end, "
            + "COALESCE(s.wechat_enabled, 1) AS wechat_enabled "
            + "FROM users u LEFT JOIN reminder_settings s ON s.user_id = u.id "
            + "WHERE u.id = #{userId} AND u.status = 'ACTIVE' AND u.deleted_at IS NULL")
    ReminderSettingsEntity findActiveUserSettings(@Param("userId") long userId);

    /** 所有正常用户的有效提醒规则；没有设置行的用户按 PRD 默认值补足。 */
    @Select("SELECT u.id AS user_id, "
            + "COALESCE(s.deadline_hours, 48) AS deadline_hours, "
            + "COALESCE(s.silent_days, 7) AS silent_days, "
            + "COALESCE(s.no_response_days, 21) AS no_response_days, "
            + "COALESCE(s.thanks_hours, 2) AS thanks_hours, "
            + "COALESCE(s.review_hour, 9) AS review_hour, "
            + "COALESCE(s.daily_limit, 2) AS daily_limit, "
            + "COALESCE(s.quiet_start, 22) AS quiet_start, "
            + "COALESCE(s.quiet_end, 8) AS quiet_end, "
            + "COALESCE(s.wechat_enabled, 1) AS wechat_enabled "
            + "FROM users u LEFT JOIN reminder_settings s ON s.user_id = u.id "
            + "WHERE u.status = 'ACTIVE' AND u.deleted_at IS NULL ORDER BY u.id")
    List<ReminderSettingsEntity> listActiveUserSettings();

    /** 截止时间落在提醒窗口内、或最近 30 天内已过截止的岗位：停机跨过截止时间后仍能补提醒。 */
    @Select("SELECT id AS job_id, deadline AS plan_deadline FROM jobs "
            + "WHERE user_id = #{userId} AND deleted_at IS NULL AND decision = 'STASHED' "
            + "AND deadline IS NOT NULL AND deadline > DATE_SUB(#{now}, INTERVAL 30 DAY) "
            + "AND deadline <= #{until} "
            + "AND NOT EXISTS (SELECT 1 FROM applications a WHERE a.user_id = jobs.user_id "
            + "AND a.job_id = jobs.id AND a.current_status NOT IN ('WITHDRAWN','REJECTED','DECLINED','ACCEPTED')) "
            + "ORDER BY deadline, id")
    List<Map<String, Object>> listDeadlineJobs(@Param("userId") long userId,
            @Param("now") LocalDateTime now, @Param("until") LocalDateTime until);

    /** 处于推进中、且最近一次状态变化已超过阈值的投递。 */
    @Select("SELECT id AS application_id, job_id, "
            + "COALESCE(status_changed_at, applied_at) AS changed_at FROM applications "
            + "WHERE user_id = #{userId} "
            + "AND current_status IN ('APPLIED', 'VIEWED', 'ASSESSMENT', 'TECH1', 'TECH2', 'HR') "
            + "AND COALESCE(status_changed_at, applied_at) <= #{threshold} ORDER BY id")
    List<Map<String, Object>> listSilentApplications(@Param("userId") long userId,
            @Param("threshold") LocalDateTime threshold);

    /** 仍停留在已投/已查看、且超过无回应阈值的投递。 */
    @Select("SELECT id AS application_id, job_id, applied_at FROM applications "
            + "WHERE user_id = #{userId} AND current_status IN ('APPLIED', 'VIEWED') "
            + "AND applied_at <= #{threshold} ORDER BY id")
    List<Map<String, Object>> listNoResponseApplications(@Param("userId") long userId,
            @Param("threshold") LocalDateTime threshold);

    /** 已完成且超过感谢信阈值的面试，应用未撤销时仍生成感谢信提醒。 */
    @Select("SELECT i.id AS interview_id, i.application_id, a.job_id, i.completed_at "
            + "FROM interviews i JOIN applications a ON a.id = i.application_id AND a.user_id = i.user_id "
            + "WHERE i.user_id = #{userId} AND i.completed_at IS NOT NULL "
            + "AND i.completed_at <= #{threshold} AND a.current_status <> 'WITHDRAWN' "
            + "ORDER BY i.completed_at, i.id")
    List<Map<String, Object>> listThanksInterviews(@Param("userId") long userId,
            @Param("threshold") LocalDateTime threshold);
}
