package com.offerdesk.module.user.job.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 放弃岗位请求。reason 进入漏斗分析，note 可选。
 */
public record JobAbandonRequest(
        @NotBlank(message = "reason 不能为空")
        @Pattern(regexp = "MISMATCH|LOCATION|SALARY|CLOSED|OTHER", message = "reason 非法")
        String reason,

        @Size(max = 255, message = "note 最多 255 字")
        String note) {
}
