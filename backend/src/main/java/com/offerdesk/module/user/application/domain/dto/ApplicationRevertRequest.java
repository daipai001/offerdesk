package com.offerdesk.module.user.application.domain.dto;

import jakarta.validation.constraints.NotNull;

/**
 * 撤销最近一次状态推进请求。version 为当前投递乐观锁版本。
 */
public record ApplicationRevertRequest(
        @NotNull(message = "version 不能为空") Integer version) {
}
