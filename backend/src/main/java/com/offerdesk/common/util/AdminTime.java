package com.offerdesk.common.util;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

/**
 * 管理端出参时间转换。
 *
 * <p>数据库会话时区固定 UTC，所有 DATETIME 值都是 UTC 墙上时间。
 * 这里把 LocalDateTime 转成带偏移量的 OffsetDateTime，让 Jackson 输出
 * 带时区的 ISO 串（application.yml 里 time-zone=UTC，最终序列化为 "…Z"），
 * 前端 new Date(...) 即可按本地时区渲染，不需要再猜时区。
 * 直接返回 LocalDateTime 会丢掉时区标记，前端会误读成当地时间。
 */
public final class AdminTime {

    private AdminTime() {
    }

    public static OffsetDateTime toOffset(LocalDateTime value) {
        return value == null ? null : value.atOffset(ZoneOffset.UTC);
    }
}