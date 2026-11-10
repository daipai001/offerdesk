package com.offerdesk.module.user.task.domain.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.OffsetDateTime;

/**
 * 标记任务完成 / 跳过后的响应。nextTask 为该投递随后自动生成的任务，没有则为 null。
 */
@JsonInclude(JsonInclude.Include.ALWAYS)
public record TaskUpdateResponse(
        String id,
        String status,
        @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd'T'HH:mm:ssXXX",
                timezone = "Asia/Shanghai") OffsetDateTime doneAt,
        TaskSummary nextTask) {
}
