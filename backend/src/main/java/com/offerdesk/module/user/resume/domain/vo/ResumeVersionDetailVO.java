package com.offerdesk.module.user.resume.domain.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * 简历版本详情：版本元数据 + 该快照当时保存的能力条目。
 * 用于在能力库中查看历史版本内容，不会改动当前能力库。
 */
@JsonInclude(JsonInclude.Include.ALWAYS)
public record ResumeVersionDetailVO(
        String id,
        String name,
        boolean isDefault,
        int itemCount,
        @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd'T'HH:mm:ssXXX",
                timezone = "Asia/Shanghai") OffsetDateTime createdAt,
        List<ResumeItemVO> items) {
}
