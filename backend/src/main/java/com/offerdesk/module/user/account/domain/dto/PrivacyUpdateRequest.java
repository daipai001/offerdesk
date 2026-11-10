package com.offerdesk.module.user.account.domain.dto;

/**
 * 隐私开关修改请求。字段为空表示不修改；至少传一个字段。
 */
public record PrivacyUpdateRequest(Boolean desensitizeBeforeParse, Boolean aiConsent) {
}
