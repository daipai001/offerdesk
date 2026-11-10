package com.offerdesk.module.user.career.domain.dto;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** 方向反馈请求：感兴趣 / 不感兴趣 / 已投递。 */
public record CareerFeedbackRequest(
        @Size(max = 32, message = "方向编码过长") String directionCode,
        @Pattern(regexp = "INTERESTED|NOT_INTERESTED|APPLIED", message = "反馈类型不合法") String feedback,
        @Size(max = 255, message = "备注最多 255 字") String note) {
}
