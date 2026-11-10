package com.offerdesk.module.user.task.domain.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.OffsetDateTime;

/**
 * 任务详情：待办和已完成任务共用。已完成任务会额外返回结果、备注和完成时间，
 * 供任务中心在只读模式下查看。
 */
@JsonInclude(JsonInclude.Include.ALWAYS)
public record TaskDetailVO(
        String id,
        String type,
        String applicationId,
        String jobId,
        String company,
        String title,
        @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd'T'HH:mm:ssXXX",
                timezone = "Asia/Shanghai") OffsetDateTime planAt,
        int overdueDays,
        String status,
        @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd'T'HH:mm:ssXXX",
                timezone = "Asia/Shanghai") OffsetDateTime doneAt,
        String result,
        String note,
        String suggestedMessage,
        int snoozeCount) {
}
