package com.offerdesk.common.paging;

import com.offerdesk.common.api.BizException;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PageSupportTest {

    @Test
    void normalizesPageSize() {
        assertEquals(20, PageSupport.pageSize(null));
        assertEquals(1, PageSupport.pageSize(1));
        assertEquals(100, PageSupport.pageSize(100));
        assertThrows(BizException.class, () -> PageSupport.pageSize(0));
        assertThrows(BizException.class, () -> PageSupport.pageSize(101));
    }

    @Test
    void decodesCursorAndRejectsInvalidDate() {
        String cursor = CursorCodec.encode("2026-11-19T10:30:00", 42L);
        PageSupport.CursorPoint point = PageSupport.decodeCursor(cursor);
        assertEquals(LocalDateTime.of(2026, 11, 19, 10, 30), point.createdAt());
        assertEquals(42L, point.id());

        PageSupport.CursorPoint empty = PageSupport.decodeCursor(null);
        assertNull(empty.createdAt());
        assertNull(empty.id());

        String invalidDate = CursorCodec.encode("not-a-date", 1L);
        assertThrows(BizException.class, () -> PageSupport.decodeCursor(invalidDate));
    }

    @Test
    void slicesExtraRowIntoHasMoreFlag() {
        PageSupport.Slice<Integer> more = PageSupport.slice(List.of(1, 2, 3), 2);
        assertEquals(List.of(1, 2), more.items());
        assertTrue(more.hasMore());

        PageSupport.Slice<Integer> exact = PageSupport.slice(List.of(1, 2), 2);
        assertEquals(List.of(1, 2), exact.items());
        assertFalse(exact.hasMore());
    }
}
