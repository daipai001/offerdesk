package com.offerdesk.module.user.export.domain.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.OffsetDateTime;

/**
 * 导出任务。downloadUrl 在文件生成后返回，前端用它下载 JSON / CSV。
 */
@JsonInclude(JsonInclude.Include.ALWAYS)
public record ExportTaskVO(
        String exportId,
        String scope,
        String format,
        String status,
        int progress,
        Integer rowCount,
        String downloadUrl,
        @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd'T'HH:mm:ssXXX",
                timezone = "Asia/Shanghai") OffsetDateTime expiresAt,
        @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd'T'HH:mm:ssXXX",
                timezone = "Asia/Shanghai") OffsetDateTime createdAt) {
}
