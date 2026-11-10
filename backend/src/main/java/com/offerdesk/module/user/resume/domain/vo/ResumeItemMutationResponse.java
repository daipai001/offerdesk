package com.offerdesk.module.user.resume.domain.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * 能力条目新增 / 修改结果。包含完整条目、归一后的标签和本次生成的版本快照 ID。
 */
@JsonInclude(JsonInclude.Include.ALWAYS)
public record ResumeItemMutationResponse(
        String id,
        String category,
        String title,
        String content,
        String metrics,
        List<String> skillTags,
        List<String> rawTags,
        List<String> normalizedTags,
        int version,
        String snapshotId,
        @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd'T'HH:mm:ssXXX",
                timezone = "Asia/Shanghai") OffsetDateTime updatedAt) {
}
