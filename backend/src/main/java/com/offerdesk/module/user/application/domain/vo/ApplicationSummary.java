package com.offerdesk.module.user.application.domain.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.OffsetDateTime;
import com.offerdesk.module.user.task.domain.vo.TaskSummary;

/**
 * 投递列表项。daysSinceChange 由后端按 status_changed_at 计算，
 * nextTask 为最近一条待办，前端据此显示卡片上的行动提示。
 */
@JsonInclude(JsonInclude.Include.ALWAYS)
public record ApplicationSummary(
        String id,
        String jobId,
        String applicationChannel,
        String company,
        String title,
        String city,
        int daysSinceChange,
        TaskSummary nextTask,
        String currentStatus,
        @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd'T'HH:mm:ssXXX",
                timezone = "Asia/Shanghai") OffsetDateTime appliedAt,
        Integer matchScore,
        String reportId,
        String resumeId,
        String resumeName,
        String resumeVersionId,
        String resumeVersionName,
        boolean resumeDeleted,
        int version) {
}
