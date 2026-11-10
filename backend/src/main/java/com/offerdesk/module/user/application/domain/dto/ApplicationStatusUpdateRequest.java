package com.offerdesk.module.user.application.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
/**
 * 推进投递状态请求，version 用于乐观锁。
 */
public record ApplicationStatusUpdateRequest(
        @NotBlank(message = "to_status 不能为空") String toStatus,
        @NotNull(message = "version 不能为空") Integer version,
        @Size(max = 512, message = "note 不能超过 512 字") String note) {
}
