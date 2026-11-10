package com.offerdesk.module.user.resume.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 新建简历请求。name 为用户内唯一的简历名称。
 */
public record ResumeCreateRequest(
        @NotBlank(message = "简历名不能为空")
        @Size(max = 40, message = "简历名最多 40 字") String name) {
}
