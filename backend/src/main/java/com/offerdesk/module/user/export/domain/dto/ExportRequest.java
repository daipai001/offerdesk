package com.offerdesk.module.user.export.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/**
 * 创建导出任务请求。JSON 为完整关系型导出，CSV 为岗位与投递扁平摘要。
 */
public record ExportRequest(
        @NotBlank(message = "scope 不能为空")
        @Pattern(regexp = "ALL|JOBS|APPLICATIONS", message = "scope 非法")
        String scope,

        @NotBlank(message = "format 不能为空")
        @Pattern(regexp = "JSON|CSV", message = "format 非法")
        String format) {
}
