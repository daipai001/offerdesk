package com.offerdesk.module.user.resume.domain.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.OffsetDateTime;

/**
 * 简历版本摘要。itemCount 来自该版本自己的快照，不受当前能力库后续编辑影响。
 */
@JsonInclude(JsonInclude.Include.ALWAYS)
public record ResumeVersionVO(
        String id,
        String name,
        boolean isDefault,
        int itemCount,
        @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd'T'HH:mm:ssXXX",
                timezone = "Asia/Shanghai") OffsetDateTime createdAt) {
}
