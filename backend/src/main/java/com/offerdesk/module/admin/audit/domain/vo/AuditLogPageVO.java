package com.offerdesk.module.admin.audit.domain.vo;

import java.util.List;

/**
 * 审计日志分页出参：items + 下一页游标 + 全量计数（契约 AuditLogPage）。
 */
public record AuditLogPageVO(List<AuditLogVO> items, String nextCursor, long total) {
}