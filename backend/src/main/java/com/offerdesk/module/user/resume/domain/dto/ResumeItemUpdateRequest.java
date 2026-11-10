package com.offerdesk.module.user.resume.domain.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * 修改能力条目请求。字段为 null 表示不修改；skill_tags 一旦提交即为全量替换。
 * version 为乐观锁，必须与当前条目版本一致。
 */
public record ResumeItemUpdateRequest(
        @Size(max = 20, message = "category 非法")
        String category,

        @Size(max = 200, message = "title 最多 200 字符")
        String title,

        @Size(max = 5000, message = "content 最多 5000 字符")
        String content,

        @Size(max = 256, message = "metrics 最多 256 字符")
        String metrics,

        @Size(max = 10, message = "skill_tags 最多 10 个")
        List<String> skillTags,

        @NotNull(message = "version 不能为空")
        Integer version) {
}
