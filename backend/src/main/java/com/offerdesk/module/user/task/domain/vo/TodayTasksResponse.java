package com.offerdesk.module.user.task.domain.vo;

import java.util.List;

/**
 * 今日任务响应：date 为本地日期，summary 同时给出待办、逾期、今日完成三个计数。
 */
public record TodayTasksResponse(String date, List<TaskSummary> items, Summary summary) {

    /** 今日页顶部三个数字，均按用户维度统计。 */
    public record Summary(long pending, long overdue, long doneToday) {
    }
}
