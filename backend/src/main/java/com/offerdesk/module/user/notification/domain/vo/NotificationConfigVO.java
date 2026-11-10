package com.offerdesk.module.user.notification.domain.vo;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * 小程序订阅消息配置：前端用它决定是否展示授权入口。
 */
@JsonInclude(JsonInclude.Include.ALWAYS)
public record NotificationConfigVO(
        boolean enabled,
        String templateId,
        String page) {
}
