package com.offerdesk.common.paging;

import java.util.List;

/**
 * 通用游标分页结果。nextCursor 为空表示没有下一页。
 */
public record CursorPage<T>(List<T> items, String nextCursor) {

    public static <T> CursorPage<T> of(List<T> items, String nextCursor) {
        return new CursorPage<>(items, nextCursor);
    }
}
