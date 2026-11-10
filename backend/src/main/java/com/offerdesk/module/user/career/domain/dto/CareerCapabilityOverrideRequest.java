package com.offerdesk.module.user.career.domain.dto;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** 用户确认或排除一条低置信度能力。 */
public record CareerCapabilityOverrideRequest(
        @Pattern(regexp = "CONFIRM|EXCLUDE|CLEAR", message = "修正类型不合法") String action,
        @Size(max = 255, message = "备注最多 255 字") String note) {
}
