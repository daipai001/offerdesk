package com.offerdesk.module.user.account.scheduler;

import com.offerdesk.module.user.account.service.PurgeService;
import com.offerdesk.common.settings.service.SystemSettingsService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 注销到期清理调度：默认每小时第 15 分钟扫描一次，可通过 offerdesk.purge.cron 覆盖。
 * 管理端「暂停清理任务」开关关闭时直接跳过本轮。
 */
@Component
public class PurgeScheduler {

    private static final Logger log = LoggerFactory.getLogger(PurgeScheduler.class);

    private final PurgeService purgeService;
    private final SystemSettingsService systemSettingsService;

    public PurgeScheduler(PurgeService purgeService, SystemSettingsService systemSettingsService) {
        this.purgeService = purgeService;
        this.systemSettingsService = systemSettingsService;
    }

    @Scheduled(cron = "${offerdesk.purge.cron:0 15 * * * *}", zone = "Asia/Shanghai")
    public void purgeExpiredAccounts() {
        if (!systemSettingsService.purgeJobEnabled()) {
            log.info("purge job paused by system settings, skip this round");
            return;
        }
        try {
            purgeService.purgeDue();
        } catch (Exception ex) {
            log.error("purge scheduler failed", ex);
        }
    }
}