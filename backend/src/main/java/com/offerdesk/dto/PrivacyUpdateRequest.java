package com.offerdesk.dto;

import jakarta.validation.constraints.NotNull;

/**
 * 隐私开关修改请求。
 */
public record PrivacyUpdateRequest(
        @NotNull(message = "desensitize_before_parse 不能为空") Boolean desensitizeBeforeParse) {
}
