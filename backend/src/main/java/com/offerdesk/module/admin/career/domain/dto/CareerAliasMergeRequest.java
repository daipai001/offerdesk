package com.offerdesk.module.admin.career.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 把 JD 中的能力别名映射到标准能力。 */
public record CareerAliasMergeRequest(
        @NotBlank(message = "别名不能为空")
        @Size(max = 128, message = "别名最多 128 字") String alias,
        @NotBlank(message = "目标能力不能为空")
        @Size(max = 64, message = "能力编码过长") String targetCapabilityCode) {
}
