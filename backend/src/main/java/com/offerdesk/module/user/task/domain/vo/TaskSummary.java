package com.offerdesk.module.user.task.domain.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.OffsetDateTime;

/**
 * 任务列表项，字段与 OpenAPI Task 契约一致。
 * 可空字段必须显式输出 null，避免被全局 non_null 策略裁掉。
 */
@JsonInclude(JsonInclude.Include.ALWAYS)
public record TaskSummary(
        String id,
        String type,
        String applicationId,
        String jobId,
        String company,
        @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd'T'HH:mm:ssXXX",
                timezone = "Asia/Shanghai") OffsetDateTime planAt,
        int overdueDays,
        String status) {
}
