package com.offerdesk.admin.vo;

import java.util.List;

/**
 * 解析任务分页出参（契约 ParseTaskPage）。
 */
public record ParseTaskPageVO(List<ParseTaskVO> items, String nextCursor, long total) {
}