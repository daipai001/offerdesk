package com.offerdesk.module.user.resume.domain.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.OffsetDateTime;

/**
 * 一份简历的摘要。isCurrent 为 true 时表示这是当前正在编辑和参与匹配的简历。
 * itemCount 是这份简历下的有效能力条目数；defaultVersionId/Name 用于记录投递时选择简历，
 * 避免把不同简历的默认版本混在一起。
 */
@JsonInclude(JsonInclude.Include.ALWAYS)
public record ResumeSummaryVO(
        String id,
        String name,
        boolean isCurrent,
        int itemCount,
        String defaultVersionId,
        String defaultVersionName,
        int versionCount,
        @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd'T'HH:mm:ssXXX",
                timezone = "Asia/Shanghai") OffsetDateTime updatedAt) {
}
