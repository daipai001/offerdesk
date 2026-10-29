package com.offerdesk.user.vo;

import java.util.List;

/**
 * 岗位历史报告列表，按创建时间倒序。
 */
public record MatchReportListResponse(List<MatchReportVO> items) {
}
