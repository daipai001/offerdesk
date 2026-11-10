package com.offerdesk.module.admin.parses.domain.vo;

import java.util.List;

/**
 * 解析任务分页出参（契约 ParseTaskPage）。
 */
public record ParseTaskPageVO(List<ParseTaskVO> items, String nextCursor, long total) {
}