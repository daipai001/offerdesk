package com.offerdesk.module.user.task.domain.vo;

import java.util.List;

/**
 * 待办任务列表，任务中心「待办」页签使用。
 */
public record PendingTasksResponse(List<TaskSummary> items) {
}
