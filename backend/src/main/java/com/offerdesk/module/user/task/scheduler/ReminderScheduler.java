package com.offerdesk.module.user.task.scheduler;

import com.offerdesk.module.user.task.service.ReminderEngine;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 提醒扫描入口：默认每小时第 5 分钟执行一次，可通过 offerdesk.reminders.cron 覆盖。
 * 联调时可临时把 cron 改成每 20 秒，验证任务生成后记得改回。
 */
@Component
public class ReminderScheduler {

    private static final Logger log = LoggerFactory.getLogger(ReminderScheduler.class);

    private final ReminderEngine reminderEngine;

    public ReminderScheduler(ReminderEngine reminderEngine) {
        this.reminderEngine = reminderEngine;
    }

    @Scheduled(cron = "${offerdesk.reminders.cron:0 5 * * * *}", zone = "Asia/Shanghai")
    public void generateReminders() {
        try {
            reminderEngine.runAll();
        } catch (Exception ex) {
            // 单次扫描失败不能中断后续调度。
            log.error("reminder scan failed", ex);
        }
    }
}
