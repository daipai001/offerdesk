package com.offerdesk.common.paging;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.offerdesk.common.api.BizException;
import org.junit.jupiter.api.Test;

class CursorCodecTest {

    @Test
    void encodesAndDecodesCursor() {
        String cursor = CursorCodec.encode("2026-10-26T10:30:00", 42L);

        CursorCodec.Cursor decoded = CursorCodec.decode(cursor);

        assertEquals("2026-10-26T10:30:00", decoded.createdAt());
        assertEquals(42L, decoded.id());
    }

    @Test
    void rejectsInvalidCursor() {
        assertThrows(BizException.class, () -> CursorCodec.decode("not-base64!"));
        assertThrows(BizException.class, () -> CursorCodec.decode("bm8tc2VwYXJhdG9y"));
    }
}
