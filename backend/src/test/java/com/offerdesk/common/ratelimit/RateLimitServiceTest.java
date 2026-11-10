package com.offerdesk.common.ratelimit;

import com.offerdesk.common.api.BizException;
import java.time.Duration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RateLimitServiceTest {

    private ValueOperations<String, String> valueOperations;
    private RateLimitService service;

    @BeforeEach
    void setUp() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        valueOperations = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(valueOperations);
        when(redis.expire(anyString(), any(Duration.class))).thenReturn(true);
        service = new RateLimitService(redis);
    }

    @Test
    void allowsRequestsUpToLimitAndRejectsNext() {
        when(valueOperations.increment(anyString())).thenReturn(1L, 2L, 3L);

        assertDoesNotThrow(() -> service.check("test", 2, Duration.ofMinutes(1)));
        assertDoesNotThrow(() -> service.check("test", 2, Duration.ofMinutes(1)));
        assertThrows(BizException.class, () -> service.check("test", 2, Duration.ofMinutes(1)));
    }

    @Test
    void failsOpenWhenRedisIsUnavailable() {
        when(valueOperations.increment(anyString())).thenThrow(new IllegalStateException("redis down"));

        assertDoesNotThrow(() -> service.check("test", 1, Duration.ofMinutes(1)));
    }

    @Test
    void strictModeFailsClosedWhenRedisIsUnavailable() {
        when(valueOperations.increment(anyString())).thenThrow(new IllegalStateException("redis down"));

        assertThrows(BizException.class,
                () -> service.checkStrict("test", 1, Duration.ofMinutes(1)));
    }
}
