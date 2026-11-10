package com.offerdesk.module.user.application.domain.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 撤销投递请求。撤销后进入 WITHDRAWN，并取消该投递下全部待办。
 */
public record ApplicationWithdrawRequest(
        @NotNull(message = "version 不能为空") Integer version,
        @Size(max = 64, message = "reason 最多 64 字") String reason,
        @Size(max = 512, message = "note 最多 512 字") String note) {
}
