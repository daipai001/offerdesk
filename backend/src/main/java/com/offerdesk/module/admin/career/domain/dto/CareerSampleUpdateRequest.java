package com.offerdesk.module.admin.career.domain.dto;

import jakarta.validation.constraints.Pattern;

/** 排除 / 恢复异常公共岗位样本。 */
public record CareerSampleUpdateRequest(
        @Pattern(regexp = "ACTIVE|EXCLUDED", message = "样本状态不合法") String status) {
}
