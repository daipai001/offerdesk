package com.offerdesk.module.user.task.controller;

import com.offerdesk.common.api.ApiResponse;
import com.offerdesk.module.user.task.domain.vo.DoneTasksResponse;
import com.offerdesk.module.user.task.domain.vo.PendingTasksResponse;
import com.offerdesk.module.user.task.domain.dto.TaskSnoozeRequest;
import com.offerdesk.module.user.task.domain.dto.TaskUpdateRequest;
import com.offerdesk.module.user.task.domain.vo.TaskDetailVO;
import com.offerdesk.module.user.task.domain.vo.TaskSnoozeResponse;
import com.offerdesk.module.user.task.domain.vo.TaskUpdateResponse;
import com.offerdesk.module.user.task.domain.vo.TodayTasksResponse;
import com.offerdesk.module.user.task.service.TaskService;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
/**
 * 任务接口：今日任务、任务中心与完成/跳过。
 */
@RestController
@RequestMapping("/api/v1/tasks")
@SecurityRequirement(name = "bearerAuth")
public class TaskController {

    private final TaskService taskService;

    public TaskController(TaskService taskService) {
        this.taskService = taskService;
    }

    @GetMapping("/today")
    public ApiResponse<TodayTasksResponse> today(
            @RequestParam(name = "date", required = false) String date,
            @RequestParam(name = "include_overdue", required = false) Boolean includeOverdue) {
        return ApiResponse.ok(taskService.todayTasks(date, includeOverdue));
    }

    @GetMapping("/pending")
    public ApiResponse<PendingTasksResponse> pending() {
        return ApiResponse.ok(taskService.pendingTasks());
    }

    @GetMapping("/done")
    public ApiResponse<DoneTasksResponse> done() {
        return ApiResponse.ok(taskService.doneTasks());
    }

    /** 任务详情：待办与已完成任务共用，已完成任务返回结果和备注。 */
    @GetMapping("/{id}")
    public ApiResponse<TaskDetailVO> detail(@PathVariable("id") long id) {
        return ApiResponse.ok(taskService.detail(id));
    }

    @PatchMapping("/{id}")
    public ApiResponse<TaskUpdateResponse> update(@PathVariable("id") long id,
            @Valid @RequestBody TaskUpdateRequest request) {
        return ApiResponse.ok(taskService.update(id, request));
    }

    @PostMapping("/{id}/snooze")
    public ApiResponse<TaskSnoozeResponse> snooze(@PathVariable("id") long id,
            @Valid @RequestBody TaskSnoozeRequest request) {
        return ApiResponse.ok(taskService.snooze(id, request));
    }
}
