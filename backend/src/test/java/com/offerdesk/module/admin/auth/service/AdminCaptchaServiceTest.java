package com.offerdesk.module.admin.auth.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.offerdesk.common.api.BizException;
import com.offerdesk.module.admin.auth.domain.vo.AdminCaptchaVO;
import com.offerdesk.module.admin.auth.service.impl.AdminCaptchaServiceImpl;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

@ExtendWith(MockitoExtension.class)
class AdminCaptchaServiceTest {

    @Mock
    private StringRedisTemplate redis;
    @Mock
    private ValueOperations<String, String> valueOps;

    @Test
    void issueStoresCodeAndRendersDataUrl() {
        when(redis.opsForValue()).thenReturn(valueOps);
        AdminCaptchaServiceImpl service = new AdminCaptchaServiceImpl(redis, true);

        AdminCaptchaVO vo = service.issue();

        assertNotNull(vo.captchaId());
        assertNotNull(vo.debugCode());
        assertTrue(vo.debugCode().matches("[A-HJ-NP-Z2-9]{4}"));
        assertTrue(vo.image().startsWith("data:image/png;base64,"));
        verify(valueOps).set(eq("admin:captcha:" + vo.captchaId()), eq(vo.debugCode()),
                eq(Duration.ofMinutes(2)));
    }

    @Test
    void issueDoesNotExposeDebugCodeWhenDisabled() {
        when(redis.opsForValue()).thenReturn(valueOps);
        AdminCaptchaServiceImpl service = new AdminCaptchaServiceImpl(redis, false);

        AdminCaptchaVO vo = service.issue();

        assertNull(vo.debugCode());
    }

    @Test
    void issueMapsRedisFailureToServiceUnavailable() {
        when(redis.opsForValue()).thenReturn(valueOps);
        doThrow(new RedisConnectionFailureException("down"))
                .when(valueOps).set(anyString(), anyString(), eq(Duration.ofMinutes(2)));
        AdminCaptchaServiceImpl service = new AdminCaptchaServiceImpl(redis, false);

        assertThrows(BizException.class, service::issue);
    }

    @Test
    void verifyConsumesCaptchaOnceAndIgnoresCase() {
        when(redis.opsForValue()).thenReturn(valueOps);
        when(valueOps.get("admin:captcha:abc")).thenReturn("WXYZ");
        when(redis.delete("admin:captcha:abc")).thenReturn(true);
        AdminCaptchaServiceImpl service = new AdminCaptchaServiceImpl(redis, false);

        assertTrue(service.verify("abc", " wxyz "));
        verify(redis).delete("admin:captcha:abc");
    }

    @Test
    void verifyRejectsBlankReusedOrMismatchedCaptcha() {
        AdminCaptchaServiceImpl service = new AdminCaptchaServiceImpl(redis, false);

        assertFalse(service.verify(null, "ABCD"));
        assertFalse(service.verify("abc", ""));
        assertFalse(service.verify(" ", "ABCD"));

        when(redis.opsForValue()).thenReturn(valueOps);
        when(valueOps.get("admin:captcha:abc")).thenReturn("ABCD");
        when(redis.delete("admin:captcha:abc")).thenReturn(false);
        assertFalse(service.verify("abc", "ABCD"));

        when(redis.delete("admin:captcha:def")).thenReturn(true);
        when(valueOps.get("admin:captcha:def")).thenReturn(null);
        assertFalse(service.verify("def", "ABCD"));

        when(redis.delete("admin:captcha:ghi")).thenReturn(true);
        when(valueOps.get("admin:captcha:ghi")).thenReturn("ABCD");
        assertFalse(service.verify("ghi", "WXYZ"));
    }

    @Test
    void verifyMapsRedisFailureToServiceUnavailable() {
        when(redis.opsForValue()).thenReturn(mock(ValueOperations.class));
        when(redis.opsForValue().get(anyString())).thenThrow(new RedisConnectionFailureException("down"));
        AdminCaptchaServiceImpl service = new AdminCaptchaServiceImpl(redis, false);

        assertThrows(BizException.class, () -> service.verify("abc", "ABCD"));
    }
}
