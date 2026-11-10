package com.offerdesk.module.admin.career.domain.vo;

import java.time.OffsetDateTime;

/** 管理端异步重建任务状态。 */
public record CareerTaskVO(String id, String type, String status, int total, int processed,
        int succeeded, int failed, String message, OffsetDateTime startedAt,
        OffsetDateTime finishedAt) {
}
