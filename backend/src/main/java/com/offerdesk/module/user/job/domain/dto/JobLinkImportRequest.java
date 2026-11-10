package com.offerdesk.module.user.job.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 链接导入 JD 请求。只抓取公网页面正文，不绕过登录或反爬。
 */
public record JobLinkImportRequest(
        @NotBlank(message = "url 不能为空")
        @Size(max = 512, message = "url 最多 512 字符") String url) {
}
