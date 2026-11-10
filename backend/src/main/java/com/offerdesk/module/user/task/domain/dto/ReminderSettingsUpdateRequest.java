package com.offerdesk.module.user.task.domain.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

/**
 * 提醒规则修改请求。字段为空表示不改。
 */
public record ReminderSettingsUpdateRequest(
        @Min(0) @Max(336) Integer deadlineHours,
        @Min(0) @Max(60) Integer silentDays,
        @Min(0) @Max(90) Integer noResponseDays,
        @Min(0) @Max(48) Integer thanksHours,
        @Min(0) @Max(23) Integer reviewHour,
        @Min(1) @Max(2) Integer dailyLimit,
        @Valid Quiet quiet,
        Boolean wechatEnabled) {

    public record Quiet(@Min(0) @Max(23) Integer start, @Min(0) @Max(23) Integer end) {
    }
}
