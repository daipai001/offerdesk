package com.offerdesk.common.settings.domain;

import java.time.LocalDateTime;

/**
 * system_settings 行映射（只读）。
 */
public class SystemSettingEntity {

    public String settingKey;
    public String settingValue;
    public LocalDateTime updatedAt;
}