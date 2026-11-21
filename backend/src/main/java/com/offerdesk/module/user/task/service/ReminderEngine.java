package com.offerdesk.module.user.task.service;

import com.offerdesk.module.user.task.domain.entity.ReminderSettingsEntity;
import com.offerdesk.module.user.task.mapper.ReminderMapper;
import com.offerdesk.module.user.task.mapper.TaskMapper;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import com.offerdesk.common.util.UserTime;
/**
 * 提醒引擎：按每个用户的提醒规则扫描业务数据，生成 follow_up_tasks。
 * 只负责待办生成；微信推送的免打扰与每日上限在后续通知发送环节处理。
 */
@Service
public class ReminderEngine {

    private static final Logger log = LoggerFactory.getLogger(ReminderEngine.class);
    private static final DateTimeFormatter DATE_KEY = DateTimeFormatter.ofPattern("yyyyMMdd");

    private static final String TYPE_DEADLINE = "DEADLINE";
    private static final String TYPE_SILENT = "SILENT_7D";
    private static final String TYPE_NO_RESPONSE = "NO_RESPONSE";
    private static final String TYPE_THANKS = "THANKS";

    private final ReminderMapper reminderMapper;
    private final TaskMapper taskMapper;

    public ReminderEngine(ReminderMapper reminderMapper, TaskMapper taskMapper) {
        this.reminderMapper = reminderMapper;
        this.taskMapper = taskMapper;
    }

    /**
     * 扫描所有正常用户。返回本次新生成的任务数，方便日志观察。
     */
    public int runAll() {
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        int created = 0;
        for (ReminderSettingsEntity settings : reminderMapper.listActiveUserSettings()) {
            created += runUser(settings, now);
        }
        if (created > 0) {
            log.info("reminder engine created {} tasks", created);
        }
        return created;
    }

    /** 单个用户刷新提醒，岗位从撤回改回已投等状态变化后立即补任务。 */
    public int runForUser(long userId) {
        ReminderSettingsEntity settings = reminderMapper.findActiveUserSettings(userId);
        return settings == null ? 0 : runUser(settings, LocalDateTime.now(ZoneOffset.UTC));
    }

    private int runUser(ReminderSettingsEntity settings, LocalDateTime now) {
        if (settings.userId == null) {
            return 0;
        }
        int created = 0;
        if (positive(settings.deadlineHours)) {
            created += createDeadlineTasks(settings.userId, settings.deadlineHours, now);
        }
        if (positive(settings.silentDays)) {
            created += createSilentTasks(settings.userId, settings.silentDays, now);
        }
        if (positive(settings.noResponseDays)) {
            created += createNoResponseTasks(settings.userId, settings.noResponseDays, now);
        }
        if (positive(settings.thanksHours)) {
            created += createThanksTasks(settings.userId, settings.thanksHours, now);
        }
        return created;
    }

    /** 截止提醒：计划时间 = 截止时间 - 提前小时数，已过提醒点则立即出现。 */
    private int createDeadlineTasks(long userId, int hours, LocalDateTime now) {
        int created = 0;
        for (Map<String, Object> row : reminderMapper.listDeadlineJobs(userId, now, now.plusHours(hours))) {
            Long jobId = toLong(row.get("job_id"));
            LocalDateTime deadline = toDateTime(row.get("plan_deadline"));
            if (jobId == null || deadline == null) {
                continue;
            }
            if (taskMapper.countPendingByJob(userId, jobId, TYPE_DEADLINE) > 0) {
                continue;
            }
            LocalDateTime planAt = clamp(deadline.minusHours(hours), now);
            String key = userId + ":JOB:" + jobId + ":DEADLINE:" + dateKey(deadline);
            created += insert(userId, null, jobId, TYPE_DEADLINE, planAt, key);
        }
        return created;
    }

    /** 沉默提醒：最近一次状态变化已超过 silent_days。 */
    private int createSilentTasks(long userId, int days, LocalDateTime now) {
        int created = 0;
        for (Map<String, Object> row : reminderMapper.listSilentApplications(userId, now.minusDays(days))) {
            Long applicationId = toLong(row.get("application_id"));
            Long jobId = toLong(row.get("job_id"));
            LocalDateTime changedAt = toDateTime(row.get("changed_at"));
            if (applicationId == null || jobId == null || changedAt == null) {
                continue;
            }
            if (taskMapper.countPendingByApplication(userId, applicationId, TYPE_SILENT) > 0) {
                continue;
            }
            LocalDateTime expectedAt = changedAt.plusDays(days);
            LocalDateTime planAt = clamp(expectedAt, now);
            String key = userId + ":APPLICATION:" + applicationId + ":SILENT_7D:" + dateKey(expectedAt);
            created += insert(userId, applicationId, jobId, TYPE_SILENT, planAt, key);
        }
        return created;
    }

    /** 无回应提醒：仍停留在 APPLIED / VIEWED 且超过设定天数。 */
    private int createNoResponseTasks(long userId, int days, LocalDateTime now) {
        int created = 0;
        for (Map<String, Object> row : reminderMapper.listNoResponseApplications(userId, now.minusDays(days))) {
            Long applicationId = toLong(row.get("application_id"));
            Long jobId = toLong(row.get("job_id"));
            LocalDateTime appliedAt = toDateTime(row.get("applied_at"));
            if (applicationId == null || jobId == null || appliedAt == null) {
                continue;
            }
            if (taskMapper.countPendingByApplication(userId, applicationId, TYPE_NO_RESPONSE) > 0) {
                continue;
            }
            LocalDateTime expectedAt = appliedAt.plusDays(days);
            LocalDateTime planAt = clamp(expectedAt, now);
            String key = userId + ":APPLICATION:" + applicationId + ":NO_RESPONSE:" + dateKey(expectedAt);
            created += insert(userId, applicationId, jobId, TYPE_NO_RESPONSE, planAt, key);
        }
        return created;
    }

    /** 感谢信提醒：面试完成超过 thanks_hours，且尚未生成过对应任务。 */
    private int createThanksTasks(long userId, int hours, LocalDateTime now) {
        int created = 0;
        for (Map<String, Object> row : reminderMapper.listThanksInterviews(userId, now.minusHours(hours))) {
            Long interviewId = toLong(row.get("interview_id"));
            Long applicationId = toLong(row.get("application_id"));
            Long jobId = toLong(row.get("job_id"));
            LocalDateTime completedAt = toDateTime(row.get("completed_at"));
            if (interviewId == null || applicationId == null || jobId == null || completedAt == null) {
                continue;
            }
            LocalDateTime planAt = clamp(completedAt.plusHours(hours), now);
            String key = userId + ":INTERVIEW:" + interviewId + ":THANKS";
            created += insert(userId, applicationId, jobId, TYPE_THANKS, planAt, key);
        }
        return created;
    }

    private int insert(long userId, Long applicationId, Long jobId, String type, LocalDateTime planAt,
            String idempotencyKey) {
        String existing = taskMapper.findStatusByKey(userId, idempotencyKey);
        if (existing != null) {
            // 已生成过：只有被关闭提醒取消的任务才允许恢复。
            return "CANCELED".equals(existing)
                    ? taskMapper.reactivateCanceled(userId, idempotencyKey, planAt) : 0;
        }
        try {
            return taskMapper.insertTask(userId, applicationId, jobId, type, planAt, idempotencyKey);
        } catch (DuplicateKeyException ex) {
            // 并发扫描时可能同时插入，忽略即可。
            return 0;
        }
    }

    private boolean positive(Integer value) {
        return value != null && value > 0;
    }

    private LocalDateTime clamp(LocalDateTime value, LocalDateTime now) {
        return value.isBefore(now) ? now : value;
    }

    private String dateKey(LocalDateTime utc) {
        return utc.atOffset(ZoneOffset.UTC).atZoneSameInstant(UserTime.ZONE).toLocalDate().format(DATE_KEY);
    }

    private Long toLong(Object value) {
        if (value instanceof Number number) {
            return number.longValue();
        }
        return value == null ? null : Long.parseLong(String.valueOf(value));
    }

    /** MySQL 驱动可能返回 LocalDateTime 或 Timestamp，这里统一转换。 */
    private LocalDateTime toDateTime(Object value) {
        if (value instanceof LocalDateTime dateTime) {
            return dateTime;
        }
        if (value instanceof Timestamp timestamp) {
            return timestamp.toLocalDateTime();
        }
        if (value instanceof OffsetDateTime dateTime) {
            return dateTime.withOffsetSameInstant(ZoneOffset.UTC).toLocalDateTime();
        }
        return null;
    }
}
