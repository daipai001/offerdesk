package com.offerdesk.module.user.task.domain.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.OffsetDateTime;

/**
 * 顺延任务后的响应，返回新的计划时间与累计顺延次数。
 */
@JsonInclude(JsonInclude.Include.ALWAYS)
public record TaskSnoozeResponse(
        String id,
        @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd'T'HH:mm:ssXXX",
                timezone = "Asia/Shanghai") OffsetDateTime planAt,
        int snoozeCount) {
}
