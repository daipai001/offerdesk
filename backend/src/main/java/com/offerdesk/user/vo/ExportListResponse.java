package com.offerdesk.user.vo;

import java.util.List;

/**
 * 导出历史列表。
 */
public record ExportListResponse(List<ExportTaskVO> items) {
}
