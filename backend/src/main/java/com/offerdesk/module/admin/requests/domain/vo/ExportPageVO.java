package com.offerdesk.module.admin.requests.domain.vo;

import java.util.List;

/**
 * 导出工单分页出参（契约 ExportPage）。
 */
public record ExportPageVO(List<ExportRequestVO> items, String nextCursor, long total) {
}