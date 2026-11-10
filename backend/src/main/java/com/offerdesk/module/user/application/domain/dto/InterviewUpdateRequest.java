package com.offerdesk.module.user.application.domain.dto;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.OffsetDateTime;

/**
 * 更新面试：改期、标记完成或记录结果。completed_at 首次写入会生成感谢信和复盘任务。
 */
public record InterviewUpdateRequest(
        OffsetDateTime completedAt,
        OffsetDateTime scheduledAt,

        @Pattern(regexp = "PENDING|PASS|FAIL|CANCELLED", message = "result 非法")
        String result,

        @Size(max = 512, message = "note 最多 512 字") String note) {
}
