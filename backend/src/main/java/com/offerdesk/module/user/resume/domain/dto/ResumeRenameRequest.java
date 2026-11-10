package com.offerdesk.module.user.resume.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 重命名简历请求。只改名称，不动条目和版本。
 */
public record ResumeRenameRequest(
        @NotBlank(message = "简历名不能为空")
        @Size(max = 40, message = "简历名最多 40 字") String name) {
}
