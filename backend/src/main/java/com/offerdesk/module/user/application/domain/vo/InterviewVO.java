package com.offerdesk.module.user.application.domain.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.offerdesk.common.util.UserTime;
import com.offerdesk.module.user.application.domain.entity.InterviewEntity;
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

    public static InterviewVO of(InterviewEntity row) {
        return new InterviewVO(
                Long.toString(row.id),
                Long.toString(row.applicationId),
                row.round,
                row.seq == null ? 1 : row.seq,
                UserTime.toOffset(row.scheduledAt),
                UserTime.toOffset(row.completedAt),
                row.result,
                row.note);
    }
}
