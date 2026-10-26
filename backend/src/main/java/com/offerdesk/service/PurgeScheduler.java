package com.offerdesk.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 注销到期清理调度：默认每小时第 15 分钟扫描一次，可通过 offerdesk.purge.cron 覆盖。
 */
@Component
public class PurgeScheduler {

    private static final Logger log = LoggerFactory.getLogger(PurgeScheduler.class);

    private final PurgeService purgeService;

    public PurgeScheduler(PurgeService purgeService) {
        this.purgeService = purgeService;
    }

    @Scheduled(cron = "${offerdesk.purge.cron:0 15 * * * *}", zone = "Asia/Shanghai")
    public void purgeExpiredAccounts() {
        try {
            purgeService.purgeDue();
        } catch (Exception ex) {
            log.error("purge scheduler failed", ex);
        }
    }
}
