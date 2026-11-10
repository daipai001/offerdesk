package com.offerdesk.module.user.task.service.impl;

import com.offerdesk.module.user.task.service.TaskService;

import com.offerdesk.common.api.BizException;
import com.offerdesk.common.api.ErrorCode;
import com.offerdesk.common.web.RequestContext;
import com.offerdesk.module.user.task.domain.entity.TaskEntity;
import com.offerdesk.module.user.task.mapper.TaskMapper;
import com.offerdesk.module.user.task.domain.vo.DoneTasksResponse;
import com.offerdesk.module.user.task.domain.vo.PendingTasksResponse;
import com.offerdesk.module.user.task.domain.vo.TaskDetailVO;
import com.offerdesk.module.user.task.domain.vo.TaskSummary;
import com.offerdesk.module.user.task.domain.dto.TaskSnoozeRequest;
import com.offerdesk.module.user.task.domain.dto.TaskUpdateRequest;
import com.offerdesk.module.user.task.domain.vo.TaskSnoozeResponse;
import com.offerdesk.module.user.task.domain.vo.TaskUpdateResponse;
import com.offerdesk.module.user.task.domain.vo.TodayTasksResponse;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 跟办任务。数据库统一存 UTC，展示与“今天”的边界按用户时区 Asia/Shanghai 计算。
 */
@Service
public class TaskServiceImpl implements TaskService {


    private static final Set<String> ACTIONS = Set.of("DONE", "SKIP");
    private static final Set<String> RESULTS = Set.of("REPLIED", "NO_REPLY", "INTERVIEW", "REJECTED", "UNKNOWN");

    private final TaskMapper taskMapper;

    public TaskServiceImpl(TaskMapper taskMapper) {
        this.taskMapper = taskMapper;
    }

    /**
     * 今日页数据：指定日期的待办（默认包含逾期）与三个统计数字。
     * 日期按 Asia/Shanghai 解释，再换算成 UTC 查询。
     */
    public TodayTasksResponse todayTasks(String date, Boolean includeOverdue) {
        long userId = RequestContext.requireUserId();
        LocalDate day = parseDate(date);
        boolean withOverdue = includeOverdue == null || includeOverdue;

        LocalDateTime startOfDayUtc = startOfDayUtc(day);
        LocalDateTime endOfDayUtc = startOfDayUtc(day.plusDays(1));

        List<TaskSummary> items = taskMapper.listDue(userId, startOfDayUtc, endOfDayUtc, withOverdue).stream()
                .map(row -> toSummary(row, day))
                .toList();

        TodayTasksResponse.Summary summary = new TodayTasksResponse.Summary(
                taskMapper.countPending(userId, startOfDayUtc, endOfDayUtc, withOverdue),
                taskMapper.countOverdue(userId, startOfDayUtc),
                taskMapper.countDoneToday(userId, startOfDayUtc, endOfDayUtc));

        return new TodayTasksResponse(day.toString(), items, summary);
    }

    /**
     * 任务中心：所有未完成任务，含尚未到日期的跟进项。
     */
    public PendingTasksResponse pendingTasks() {
        long userId = RequestContext.requireUserId();
        LocalDate day = today();
        List<TaskSummary> items = taskMapper.listAllPending(userId).stream()
                .map(row -> toSummary(row, day))
                .toList();
        return new PendingTasksResponse(items);
    }

    /**
     * 任务中心“已完成”页签：最近 50 条已完成任务。
     */
    public DoneTasksResponse doneTasks() {
        long userId = RequestContext.requireUserId();
        LocalDate day = today();
        List<TaskSummary> items = taskMapper.listDone(userId, 50).stream()
                .map(row -> toSummary(row, day))
                .toList();
        return new DoneTasksResponse(items);
    }

    /** 任务详情：已完成任务也返回结果、备注和完成时间，供只读查看。 */
    public TaskDetailVO detail(long taskId) {
        long userId = RequestContext.requireUserId();
        TaskEntity task = taskMapper.findById(userId, taskId);
        if (task == null) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        LocalDate planDate = localDate(task.planAt);
        int overdueDays = planDate == null ? 0
                : (int) Math.max(0, ChronoUnit.DAYS.between(planDate, today()));
        return new TaskDetailVO(
                Long.toString(task.id),
                task.taskType,
                toId(task.applicationId),
                toId(task.jobId),
                task.company,
                task.title,
                toOffsetDateTime(task.planAt),
                overdueDays,
                task.status,
                toOffsetDateTime(task.doneAt),
                task.result,
                task.note,
                task.suggestedMessage,
                task.snoozeCount == null ? 0 : task.snoozeCount);
    }

    /**
     * 完成或跳过任务。只有 PENDING 状态可操作，重复提交会返回 40901。
     */
    @Transactional
    public TaskUpdateResponse update(long taskId, TaskUpdateRequest request) {
        long userId = RequestContext.requireUserId();
        String action = request.action() == null ? "" : request.action().trim().toUpperCase(Locale.ROOT);
        if (!ACTIONS.contains(action)) {
            throw new BizException(ErrorCode.INVALID_PARAM, "action 只能是 DONE 或 SKIP");
        }
        String result = normalizeResult(request.result());

        TaskEntity task = taskMapper.findById(userId, taskId);
        if (task == null) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        if (!"PENDING".equals(task.status)) {
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION, "任务已处理");
        }

        boolean done = "DONE".equals(action);
        if (done && "DEADLINE".equals(task.taskType)) {
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION,
                    "截止提醒不能直接完成，请先记录投递或跳过");
        }
        String status = done ? "DONE" : "SKIPPED";
        LocalDateTime doneAt = done ? LocalDateTime.now(ZoneOffset.UTC) : null;
        int updated = taskMapper.completePending(userId, taskId, status, doneAt,
                done ? result : null, request.note(),
                done ? request.message() : null);
        if (updated == 0) {
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION, "任务已处理");
        }

        return new TaskUpdateResponse(Long.toString(taskId), status, toOffsetDateTime(doneAt), null);
    }

    /**
     * 顺延任务：最多 2 次，新的计划时间必须晚于当前时间。
     */
    @Transactional
    public TaskSnoozeResponse snooze(long taskId, TaskSnoozeRequest request) {
        long userId = RequestContext.requireUserId();
        TaskEntity task = taskMapper.findById(userId, taskId);
        if (task == null) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        if (!"PENDING".equals(task.status)) {
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION, "任务已处理");
        }
        int snoozeCount = task.snoozeCount == null ? 0 : task.snoozeCount;
        if (snoozeCount >= 2) {
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION, "最多顺延 2 次");
        }

        LocalDateTime untilUtc = request.until().withOffsetSameInstant(ZoneOffset.UTC).toLocalDateTime();
        if (!untilUtc.isAfter(LocalDateTime.now(ZoneOffset.UTC))) {
            throw new BizException(ErrorCode.INVALID_PARAM, "顺延时间必须晚于当前时间");
        }
        if (taskMapper.snooze(userId, taskId, untilUtc) == 0) {
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION, "任务已处理");
        }
        return new TaskSnoozeResponse(Long.toString(taskId), toOffsetDateTime(untilUtc), snoozeCount + 1);
    }

    /**
     * 供投递列表复用：把任务行转成 OpenAPI Task 契约形状。
     */
    public TaskSummary toSummary(TaskEntity row, LocalDate today) {
        LocalDate planDate = localDate(row.planAt);
        int overdueDays = planDate == null ? 0 : (int) Math.max(0, ChronoUnit.DAYS.between(planDate, today));
        return new TaskSummary(
                Long.toString(row.id),
                row.taskType,
                toId(row.applicationId),
                toId(row.jobId),
                row.company,
                toOffsetDateTime(row.planAt),
                overdueDays,
                row.status);
    }

    /** 把上海时区的当天 00:00 换算成 UTC，供数据库比较。 */
    public LocalDateTime startOfDayUtc(LocalDate day) {
        return day.atStartOfDay(USER_ZONE).withZoneSameInstant(ZoneOffset.UTC).toLocalDateTime();
    }

    /** 当前用户时区下的今天。 */
    public LocalDate today() {
        return LocalDate.now(USER_ZONE);
    }

    private LocalDate parseDate(String date) {
        if (date == null || date.isBlank()) {
            return today();
        }
        try {
            return LocalDate.parse(date.trim());
        } catch (DateTimeParseException ex) {
            throw new BizException(ErrorCode.INVALID_PARAM, "date 格式应为 YYYY-MM-DD");
        }
    }

    private String normalizeResult(String result) {
        if (result == null || result.isBlank()) {
            return null;
        }
        String normalized = result.trim().toUpperCase(Locale.ROOT);
        if (!RESULTS.contains(normalized)) {
            throw new BizException(ErrorCode.INVALID_PARAM, "result 非法");
        }
        return normalized;
    }

    private LocalDate localDate(LocalDateTime utc) {
        return utc == null ? null : utc.atOffset(ZoneOffset.UTC).atZoneSameInstant(USER_ZONE).toLocalDate();
    }

    private OffsetDateTime toOffsetDateTime(LocalDateTime utc) {
        return utc == null ? null : utc.atOffset(ZoneOffset.UTC).atZoneSameInstant(USER_ZONE).toOffsetDateTime();
    }

    private String toId(Long id) {
        return id == null ? null : Long.toString(id);
    }
}
