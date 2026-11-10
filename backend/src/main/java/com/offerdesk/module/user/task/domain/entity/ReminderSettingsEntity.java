package com.offerdesk.module.user.task.domain.entity;

import java.time.LocalDateTime;

/**
 * reminder_settings 表映射。站内渠道恒开，wechatEnabled 只控制微信推送。
 */
public class ReminderSettingsEntity {

    public Long id;
    public Long userId;
    public Integer deadlineHours;
    public Integer silentDays;
    public Integer noResponseDays;
    public Integer thanksHours;
    public Integer reviewHour;
    public Integer dailyLimit;
    public Integer quietStart;
    public Integer quietEnd;
    public Boolean wechatEnabled;
    public LocalDateTime createdAt;
    public LocalDateTime updatedAt;
}
