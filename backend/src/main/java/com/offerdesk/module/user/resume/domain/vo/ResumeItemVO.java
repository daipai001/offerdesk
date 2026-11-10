package com.offerdesk.module.user.resume.domain.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * 能力条目对外结构。skillTags 为归一后的标准标签，rawTags 保留用户原始输入，
 * 便于后续修改和追溯。
 */
@JsonInclude(JsonInclude.Include.ALWAYS)
public record ResumeItemVO(
        String id,
        String category,
        String title,
        String content,
        String metrics,
        List<String> skillTags,
        List<String> rawTags,
        int version,
        @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd'T'HH:mm:ssXXX",
                timezone = "Asia/Shanghai") OffsetDateTime updatedAt) {
}
