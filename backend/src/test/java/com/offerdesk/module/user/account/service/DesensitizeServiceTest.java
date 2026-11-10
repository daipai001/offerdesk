package com.offerdesk.module.user.account.service;

import com.offerdesk.module.user.account.mapper.UserMapper;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DesensitizeServiceTest {

    private final DesensitizeService service = new DesensitizeService(Mockito.mock(UserMapper.class));

    @Test
    void masksPhoneEmailIdCardAndExplicitName() {
        String masked = service.mask("手机 13800138000，邮箱 alice@example.com，身份证 110101199001011234，姓名：张三");

        assertFalse(masked.contains("13800138000"));
        assertFalse(masked.contains("alice@example.com"));
        assertFalse(masked.contains("110101199001011234"));
        assertFalse(masked.contains("姓名：张三"));
        assertTrue(masked.contains("[手机号已脱敏]"));
        assertTrue(masked.contains("[邮箱已脱敏]"));
        assertTrue(masked.contains("[身份证已脱敏]"));
        assertTrue(masked.contains("姓名：[姓名已脱敏]"));
    }

    @Test
    void leavesOrdinaryTextUntouched() {
        assertEquals("Java 后端开发，3 年经验", service.mask("Java 后端开发，3 年经验"));
    }

    private static void assertEquals(String expected, String actual) {
        org.junit.jupiter.api.Assertions.assertEquals(expected, actual);
    }
}
