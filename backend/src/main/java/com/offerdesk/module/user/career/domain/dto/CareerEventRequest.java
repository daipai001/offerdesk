package com.offerdesk.module.user.career.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 职业方向漏斗事件。 */
public record CareerEventRequest(
        @NotBlank(message = "事件类型不能为空")
        @Size(max = 32, message = "事件类型过长") String eventType,
        @Size(max = 32, message = "方向编码过长") String directionCode,
        Long jobId,
        @Size(max = 16, message = "来源过长") String source) {
}
