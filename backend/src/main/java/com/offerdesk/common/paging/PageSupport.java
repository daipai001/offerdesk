package com.offerdesk.common.paging;

import com.offerdesk.common.api.BizException;
import com.offerdesk.common.api.ErrorCode;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;

/**
 * 列表接口共用分页规则：limit 边界、cursor 解码、多取一条判断 hasMore。
 *
 * <p>只统一“参数解析”，不改变各接口自己的排序字段和游标字段名。
 */
public final class PageSupport {

    public static final int DEFAULT_PAGE_SIZE = 20;
    public static final int MAX_PAGE_SIZE = 100;

    private PageSupport() {
    }

    public static int pageSize(Integer limit) {
        int size = limit == null ? DEFAULT_PAGE_SIZE : limit;
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new BizException(ErrorCode.INVALID_PARAM, "limit 必须在 1 到 100 之间");
        }
        return size;
    }

    /**
     * 解码 cursor，并把其中的 createdAt 转成数据库使用的 UTC LocalDateTime。
     * cursor 为空时返回两个 null，调用方直接传给 Mapper 即可。
     */
    public static CursorPoint decodeCursor(String cursor) {
        CursorCodec.Cursor decoded = CursorCodec.decode(cursor);
        if (decoded == null) {
            return new CursorPoint(null, null);
        }
        try {
            return new CursorPoint(LocalDateTime.parse(decoded.createdAt()), decoded.id());
        } catch (DateTimeParseException ex) {
            throw new BizException(ErrorCode.INVALID_PARAM, "cursor 非法");
        }
    }

    /**
     * rows 为“pageSize + 1”条查询结果；超出部分只用于判断是否还有下一页。
     */
    public static <T> Slice<T> slice(List<T> rows, int pageSize) {
        boolean hasMore = rows.size() > pageSize;
        List<T> items = hasMore ? new ArrayList<>(rows.subList(0, pageSize)) : rows;
        return new Slice<>(items, hasMore);
    }

    public record CursorPoint(LocalDateTime createdAt, Long id) {
    }

    public record Slice<T>(List<T> items, boolean hasMore) {
    }
}
