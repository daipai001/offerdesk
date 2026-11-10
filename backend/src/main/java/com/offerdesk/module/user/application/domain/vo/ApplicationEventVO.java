package com.offerdesk.module.user.application.domain.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.OffsetDateTime;

/**
 * 投递时间线事件。seq 保证同一投递内顺序稳定，fromStatus 为空表示创建投递。
 */
@JsonInclude(JsonInclude.Include.ALWAYS)
public record ApplicationEventVO(
        String id,
        int seq,
        String eventType,
        String fromStatus,
        String toStatus,
        String actor,
        String note,
        @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd'T'HH:mm:ssXXX",
                timezone = "Asia/Shanghai") OffsetDateTime occurredAt) {
}
