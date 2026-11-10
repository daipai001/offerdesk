package com.offerdesk.module.user.application.domain.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.OffsetDateTime;

/**
 * 面试场次。scheduledAt 是约定时间，completedAt 是实际完成时间。
 */
@JsonInclude(JsonInclude.Include.ALWAYS)
public record InterviewVO(
        String id,
        String applicationId,
        String round,
        int seq,
        @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd'T'HH:mm:ssXXX",
                timezone = "Asia/Shanghai") OffsetDateTime scheduledAt,
        @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd'T'HH:mm:ssXXX",
                timezone = "Asia/Shanghai") OffsetDateTime completedAt,
        String result,
        String note) {
}
