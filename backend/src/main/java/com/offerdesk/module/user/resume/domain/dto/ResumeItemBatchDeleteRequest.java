package com.offerdesk.module.user.resume.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * 批量删除能力条目请求。一次最多 50 条，删除为软删并生成一个新版本快照。
 */
public record ResumeItemBatchDeleteRequest(
        @NotEmpty(message = "请选择要删除的能力")
        @Size(max = 50, message = "一次最多删除 50 条")
        List<@NotBlank(message = "能力 id 不能为空") String> ids) {
}
