package com.offerdesk.common.ratelimit;

import com.offerdesk.common.api.BizException;
import com.offerdesk.common.api.ErrorCode;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

/**
 * 固定窗口限流：用于登录、AI、文件导入和导出等成本较高的入口。
 *
 * <p>限流依赖 Redis，但 Redis 异常时选择 fail-open，避免基础设施抖动直接把业务全部拒绝。</p>
 */
@Service
public class RateLimitService {

    private static final Logger log = LoggerFactory.getLogger(RateLimitService.class);
    private static final String PREFIX = "rate:";

    private final StringRedisTemplate redis;

    public RateLimitService(StringRedisTemplate redis) {
        this.redis = redis;
    }

    /** 按用户维度限流。 */
    public void checkUser(String scope, long userId, int limit, Duration window) {
        check(scope + ":u:" + userId, limit, window);
    }

    /** 按任意稳定维度限流，例如登录 IP。 */
    public void check(String key, int limit, Duration window) {
        long windowMillis = Math.max(1_000L, window.toMillis());
        long bucket = System.currentTimeMillis() / windowMillis;
        String redisKey = PREFIX + key + ":" + bucket;
        try {
            Long count = redis.opsForValue().increment(redisKey);
            if (count == null) {
                return;
            }
            if (count == 1L) {
                redis.expire(redisKey, window.plusSeconds(5));
            }
            if (count > limit) {
                throw new BizException(ErrorCode.RATE_LIMITED);
            }
        } catch (BizException ex) {
            throw ex;
        } catch (Exception ex) {
            log.warn("rate limit check failed, key={}, fail-open: {}", key, ex.getMessage());
        }
    }
}
