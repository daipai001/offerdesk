package com.offerdesk.module.admin.settings.domain.vo;

import java.time.OffsetDateTime;
import java.util.List;

/** 系统设置页的数据库备份状态。 */
public record AdminBackupVO(int retentionDays, List<BackupFile> files) {

    public record BackupFile(String fileName, long size, OffsetDateTime createdAt) {
    }
}
