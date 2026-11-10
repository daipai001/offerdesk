package com.offerdesk.module.user.application.domain.vo;

/**
 * 状态推进结果。version 为乐观锁新版本，event 为本次生成的时间线事件。
 */
public record ApplicationStatusUpdateResponse(
        String id,
        String currentStatus,
        int version,
        ApplicationEventVO event) {
}
