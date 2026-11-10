package com.offerdesk.module.user.task.domain.dto;

import jakarta.validation.constraints.NotNull;
import java.time.OffsetDateTime;

/**
 * 顺延任务请求。until 为新的计划时间，必须晚于当前时间。
 */
public record TaskSnoozeRequest(@NotNull(message = "until 不能为空") OffsetDateTime until) {
}
