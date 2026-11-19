package com.offerdesk.common.ratelimit;

import com.offerdesk.common.api.BizException;
import java.time.Duration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;

class RateLimitServiceTest {

    private StringRedisTemplate redis;
    private RateLimitService service;

    @BeforeEach
    void setUp() {
        redis = mock(StringRedisTemplate.class);
        service = new RateLimitService(redis);
    }

    @Test
    void allowsRequestsUpToLimitAndRejectsNext() {
        doReturn(1L, 2L, 3L).when(redis).execute(any(RedisScript.class), anyList(), any());

        assertDoesNotThrow(() -> service.check("test", 2, Duration.ofMinutes(1)));
        assertDoesNotThrow(() -> service.check("test", 2, Duration.ofMinutes(1)));
        assertThrows(BizException.class, () -> service.check("test", 2, Duration.ofMinutes(1)));
    }

    @Test
    void failsOpenWhenRedisIsUnavailable() {
        doThrow(new IllegalStateException("redis down"))
                .when(redis).execute(any(RedisScript.class), anyList(), any());

        assertDoesNotThrow(() -> service.check("test", 1, Duration.ofMinutes(1)));
    }

    @Test
    void strictModeFailsClosedWhenRedisIsUnavailable() {
        doThrow(new IllegalStateException("redis down"))
                .when(redis).execute(any(RedisScript.class), anyList(), any());

        assertThrows(BizException.class,
                () -> service.checkStrict("test", 1, Duration.ofMinutes(1)));
    }
}
