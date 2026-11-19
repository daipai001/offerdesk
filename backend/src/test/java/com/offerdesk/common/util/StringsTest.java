package com.offerdesk.common.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class StringsTest {

    @Test
    void normalizesBlankStrings() {
        assertEquals("abc", Strings.blankToNull("  abc  "));
        assertNull(Strings.blankToNull("   "));
        assertNull(Strings.blankToNull(null));
    }

    @Test
    void truncatesWithoutAndWithEllipsis() {
        assertEquals("abc", Strings.truncate("abcdef", 3));
        assertEquals("", Strings.truncate("abcdef", 0));
        assertEquals("abc…", Strings.truncateEllipsis("abcdef", 4));
        assertEquals("…", Strings.truncateEllipsis("abcdef", 1));
        assertEquals("abcdef", Strings.truncateEllipsis("abcdef", 6));
    }
}
