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
 * <p>{@link #check} 在 Redis 异常时 fail-open，适合可降级的普通入口；
 * {@link #checkStrict} 在 Redis 异常时 fail-closed，用于登录、AI 等安全敏感入口。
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

    /** 按用户维度严格限流：Redis 不可用时拒绝请求。 */
    public void checkUserStrict(String scope, long userId, int limit, Duration window) {
        checkStrict(scope + ":u:" + userId, limit, window);
    }

    /** 按任意稳定维度限流，例如登录 IP。 */
    public void check(String key, int limit, Duration window) {
        doCheck(key, limit, window, true);
    }

    /** 严格限流：Redis 不可用时拒绝请求，避免登录/AI 保护静默失效。 */
    public void checkStrict(String key, int limit, Duration window) {
        doCheck(key, limit, window, false);
    }

    private void doCheck(String key, int limit, Duration window, boolean failOpen) {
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
            if (failOpen) {
                log.warn("rate limit check failed, key={}, fail-open: {}", key, ex.getMessage());
                return;
            }
            log.error("rate limit check failed, key={}, fail-closed: {}", key, ex.getMessage());
            throw new BizException(ErrorCode.SERVICE_UNAVAILABLE, "限流服务暂不可用，请稍后重试");
        }
    }
}
