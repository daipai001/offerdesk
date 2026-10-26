package com.offerdesk.common.paging;

import com.offerdesk.common.api.BizException;
import com.offerdesk.common.api.ErrorCode;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

/**
 * 游标格式：base64url(created_at|id)，与接口文档 1.4 一致。
 */
public final class CursorCodec {

    private CursorCodec() {
    }

    public static String encode(String createdAt, long id) {
        String raw = createdAt + "|" + id;
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    public static Cursor decode(String cursor) {
        if (cursor == null || cursor.isBlank()) {
            return null;
        }
        try {
            String raw = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
            int separator = raw.lastIndexOf('|');
            if (separator <= 0 || separator == raw.length() - 1) {
                throw new IllegalArgumentException("invalid cursor");
            }
            return new Cursor(raw.substring(0, separator), Long.parseLong(raw.substring(separator + 1)));
        } catch (IllegalArgumentException ex) {
            throw new BizException(ErrorCode.INVALID_PARAM, "cursor 非法");
        }
    }

    public record Cursor(String createdAt, long id) {
    }
}
