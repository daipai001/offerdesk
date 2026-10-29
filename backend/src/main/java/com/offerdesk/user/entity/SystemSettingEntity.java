package com.offerdesk.user.entity;

import java.time.LocalDateTime;

/**
 * system_settings 行映射（只读）。
 */
public class SystemSettingEntity {

    public String settingKey;
    public String settingValue;
    public LocalDateTime updatedAt;
}