package com.offerdesk.module.user.application.domain.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.offerdesk.common.util.UserTime;
import com.offerdesk.module.user.application.domain.entity.ReviewEntity;
import java.time.OffsetDateTime;

/**
 * 面试复盘。summary 保留给后续结构化摘要，目前为空。
 */
@JsonInclude(JsonInclude.Include.ALWAYS)
public record ReviewVO(
        String id,
        String applicationId,
        String round,
        String rawText,
        Object summary,
        @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd'T'HH:mm:ssXXX",
                timezone = "Asia/Shanghai") OffsetDateTime createdAt) {

    public static ReviewVO of(ReviewEntity row) {
        return new ReviewVO(
                Long.toString(row.id),
                Long.toString(row.applicationId),
                row.round,
                row.rawText,
                null,
                UserTime.toOffset(row.createdAt));
    }
}
