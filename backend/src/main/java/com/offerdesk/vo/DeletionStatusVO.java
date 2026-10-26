package com.offerdesk.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.OffsetDateTime;

/**
 * 注销状态：ACTIVE 表示未申请，PENDING_DELETE 表示处于冷静期。
 */
@JsonInclude(JsonInclude.Include.ALWAYS)
public record DeletionStatusVO(
        String status,
        @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd'T'HH:mm:ssXXX",
                timezone = "Asia/Shanghai") OffsetDateTime requestedAt,
        @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd'T'HH:mm:ssXXX",
                timezone = "Asia/Shanghai") OffsetDateTime purgeAt,
        boolean exportAvailable) {
}
