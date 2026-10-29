package com.offerdesk.user.vo;

import java.util.List;

/**
 * 已完成任务列表，供任务中心的“已完成”页签使用。
 */
public record DoneTasksResponse(List<TaskSummary> items) {
}
