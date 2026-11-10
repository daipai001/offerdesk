package com.offerdesk.module.user.export.domain.vo;

import java.util.List;

/**
 * 导出历史列表。
 */
public record ExportListResponse(List<ExportTaskVO> items) {
}
