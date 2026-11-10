package com.offerdesk.module.user.resume.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * 新增能力条目请求。category 只允许 PROJECT / INTERNSHIP / SKILL / AWARD。
 */
public record ResumeItemCreateRequest(
        @NotBlank(message = "category 不能为空")
        @Pattern(regexp = "PROJECT|INTERNSHIP|SKILL|AWARD", message = "category 非法")
        String category,

        @NotBlank(message = "title 不能为空")
        @Size(max = 200, message = "title 最多 200 字符")
        String title,

        @NotBlank(message = "content 不能为空")
        @Size(max = 5000, message = "content 最多 5000 字符")
        String content,

        @Size(max = 256, message = "metrics 最多 256 字符")
        String metrics,

        @Size(max = 10, message = "skill_tags 最多 10 个")
        List<String> skillTags) {
}
