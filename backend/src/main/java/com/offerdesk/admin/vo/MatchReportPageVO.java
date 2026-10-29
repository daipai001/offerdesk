package com.offerdesk.admin.vo;

import java.util.List;

/**
 * 匹配报告分页出参（契约 MatchReportPage）。
 */
public record MatchReportPageVO(List<MatchReportVO> items, String nextCursor, long total) {
}