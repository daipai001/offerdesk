package com.offerdesk.common.util;

import java.time.LocalDate;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class UserTimeTest {

    @Test
    void convertsUtcToShanghaiOffsetAndBack() {
        LocalDateTime utc = LocalDateTime.of(2026, 11, 19, 0, 0);
        assertEquals("2026-11-19T08:00+08:00", UserTime.toOffset(utc).toString());
        assertEquals(utc, UserTime.toUtc(UserTime.toOffset(utc)));
        assertNull(UserTime.toOffset(null));
        assertNull(UserTime.toUtc(null));
    }

    @Test
    void convertsUserLocalDayBoundaryToUtc() {
        LocalDate day = LocalDate.of(2026, 11, 19);
        assertEquals(LocalDateTime.of(2026, 11, 18, 16, 0), UserTime.startOfDayUtc(day));
        assertEquals(LocalDateTime.of(2026, 11, 19, 16, 0), UserTime.startOfNextDayUtc(day));
        assertEquals(day, UserTime.localDate(LocalDateTime.of(2026, 11, 19, 0, 0)));
    }
}
