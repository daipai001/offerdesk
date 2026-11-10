package com.offerdesk.module.admin.requests.domain.dto;

/**
 * 创建导出工单请求。
 * format 可空，默认 JSON；取值校验在 Service 做（要给出明确的中文错误提示）。
 */
public record ExportCreateRequest(String format) {
}