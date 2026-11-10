package com.offerdesk.module.user.notification.domain.vo;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * 通知授权结果。quota_left 由服务端维护，客户端只读。
 */
@JsonInclude(JsonInclude.Include.ALWAYS)
public record NotificationConsentVO(
        String channel,
        String templateId,
        String status,
        int quotaLeft) {
}
