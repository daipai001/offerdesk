package com.offerdesk.module.user.notification.scheduler;

import com.offerdesk.module.user.notification.service.WeChatSubscribeNotifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 微信订阅消息调度：默认每 5 分钟扫描一次到期未推送的待办。
 * 可通过 offerdesk.wechat.subscribe.cron 覆盖。
 */
@Component
public class NotificationScheduler {

    private static final Logger log = LoggerFactory.getLogger(NotificationScheduler.class);

    private final WeChatSubscribeNotifier notifier;

    public NotificationScheduler(WeChatSubscribeNotifier notifier) {
        this.notifier = notifier;
    }

    @Scheduled(cron = "${offerdesk.wechat.subscribe.cron:0 */5 * * * *}", zone = "Asia/Shanghai")
    public void dispatch() {
        try {
            notifier.dispatchDue();
        } catch (Exception ex) {
            log.error("wechat notification dispatch failed", ex);
        }
    }
}
