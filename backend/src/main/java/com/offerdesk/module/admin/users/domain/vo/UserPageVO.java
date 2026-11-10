package com.offerdesk.module.admin.users.domain.vo;

import java.util.List;

/**
 * 用户列表分页出参：items + 下一页游标 + 全量计数。
 * 与用户端的游标分页一致，next_cursor 为空表示没有下一页。
 */
public record UserPageVO(List<UserSummaryVO> items, String nextCursor, long total) {
}