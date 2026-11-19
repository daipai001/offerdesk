package com.offerdesk.common.util;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;

/**
 * 用户端时间口径：数据库存 UTC，接口按 Asia/Shanghai 输出。
 *
 * <p>所有用户端 Service 统一使用这里的方法，避免每个类各写一份
 * {@code atOffset(UTC).atZoneSameInstant(...)}。管理端时间口径见 {@link AdminTime}。
 */
public final class UserTime {

    public static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    private UserTime() {
    }

    /** UTC 墙上时间 → 带 +08:00 偏移的接口时间。 */
    public static OffsetDateTime toOffset(LocalDateTime utc) {
        return utc == null ? null
                : utc.atOffset(ZoneOffset.UTC).atZoneSameInstant(ZONE).toOffsetDateTime();
    }

    /** 接口时间 → UTC 墙上时间。 */
    public static LocalDateTime toUtc(OffsetDateTime value) {
        return value == null ? null : value.withOffsetSameInstant(ZoneOffset.UTC).toLocalDateTime();
    }

    /** 用户本地某天 00:00 → UTC 墙上时间。 */
    public static LocalDateTime startOfDayUtc(LocalDate day) {
        return day == null ? null
                : day.atStartOfDay(ZONE).withZoneSameInstant(ZoneOffset.UTC).toLocalDateTime();
    }

    /** 用户本地某天结束后的 00:00（次日开始）→ UTC 墙上时间，便于半开区间查询。 */
    public static LocalDateTime startOfNextDayUtc(LocalDate day) {
        return day == null ? null
                : day.plusDays(1).atStartOfDay(ZONE).withZoneSameInstant(ZoneOffset.UTC).toLocalDateTime();
    }

    /** UTC 墙上时间 → 用户本地日期。 */
    public static LocalDate localDate(LocalDateTime utc) {
        return utc == null ? null : utc.atOffset(ZoneOffset.UTC).atZoneSameInstant(ZONE).toLocalDate();
    }
}
