package com.offerdesk.module.admin.settings.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** 每日自动数据库备份；保留天数由管理端 backupDays 控制。 */
@Component
public class DatabaseBackupScheduler {

    private static final Logger log = LoggerFactory.getLogger(DatabaseBackupScheduler.class);

    private final DatabaseBackupService backupService;
    private final boolean enabled;

    public DatabaseBackupScheduler(DatabaseBackupService backupService,
            @Value("${offerdesk.backup.enabled:true}") boolean enabled) {
        this.backupService = backupService;
        this.enabled = enabled;
    }

    @Scheduled(cron = "${offerdesk.backup.cron:0 20 3 * * *}", zone = "Asia/Shanghai")
    public void backupDaily() {
        if (!enabled) {
            return;
        }
        try {
            backupService.backupNow("SCHEDULED");
        } catch (Exception ex) {
            log.error("scheduled database backup failed: {}", ex.getMessage());
        }
    }
}
