package com.offerdesk.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.offerdesk.dto.ResumeImportItem;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * 简历上传解析结果：先返回候选条目，等用户确认后再写入能力库。
 */
@JsonInclude(JsonInclude.Include.ALWAYS)
public record ResumeImportVO(
        String importId,
        String status,
        String originalName,
        List<ResumeImportItem> items,
        @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd'T'HH:mm:ssXXX",
                timezone = "Asia/Shanghai") OffsetDateTime expiresAt) {
}
