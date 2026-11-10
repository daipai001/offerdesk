package com.offerdesk.module.user.task.service;

import com.offerdesk.module.user.task.domain.dto.TaskSnoozeRequest;
import com.offerdesk.module.user.task.domain.dto.TaskUpdateRequest;
import com.offerdesk.module.user.task.domain.entity.TaskEntity;
import com.offerdesk.module.user.task.domain.vo.DoneTasksResponse;
import com.offerdesk.module.user.task.domain.vo.PendingTasksResponse;
import com.offerdesk.module.user.task.domain.vo.TaskDetailVO;
import com.offerdesk.module.user.task.domain.vo.TaskSnoozeResponse;
import com.offerdesk.module.user.task.domain.vo.TaskSummary;
import com.offerdesk.module.user.task.domain.vo.TaskUpdateResponse;
import com.offerdesk.module.user.task.domain.vo.TodayTasksResponse;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;

public interface TaskService {

    java.time.ZoneId USER_ZONE = java.time.ZoneId.of("Asia/Shanghai");

    TodayTasksResponse todayTasks(String date, Boolean includeOverdue);
    PendingTasksResponse pendingTasks();
    DoneTasksResponse doneTasks();
    TaskDetailVO detail(long taskId);
    TaskUpdateResponse update(long taskId, TaskUpdateRequest request);
    TaskSnoozeResponse snooze(long taskId, TaskSnoozeRequest request);
    TaskSummary toSummary(TaskEntity row, LocalDate today);
    LocalDateTime startOfDayUtc(LocalDate day);
    LocalDate today();
}
