package com.offerdesk.module.user.task.domain.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.OffsetDateTime;

/**
 * 提醒规则。reviewHour 为 0 表示 0 点，不是关闭；其他 *_hours / *_days 为 0 表示关闭。
 */
@JsonInclude(JsonInclude.Include.ALWAYS)
public record ReminderSettingsVO(
        int deadlineHours,
        int silentDays,
        int noResponseDays,
        int thanksHours,
        int reviewHour,
        int dailyLimit,
        Quiet quiet,
        boolean wechatEnabled,
        boolean inappEnabled,
        @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd'T'HH:mm:ssXXX",
                timezone = "Asia/Shanghai") OffsetDateTime updatedAt) {

    public record Quiet(int start, int end) {
    }
}
