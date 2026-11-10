package com.offerdesk.module.user.auth.security;

import java.time.Duration;
import java.util.HashSet;
import java.util.Set;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * refresh_token 只保存 jti 与用户映射，不落 MySQL。
 */
@Component
public class TokenStore {

    private static final String PREFIX = "auth:refresh:";

    private final StringRedisTemplate redis;

    public TokenStore(StringRedisTemplate redis) {
        this.redis = redis;
    }

    public void saveRefresh(String jti, long userId, long ttlSeconds) {
        redis.opsForValue().set(PREFIX + jti, Long.toString(userId), Duration.ofSeconds(ttlSeconds));
    }

    /** 原子消费 refresh_token：DEL 返回 true 才表示本次轮换抢到了令牌。 */
    public boolean consumeRefresh(String jti) {
        return Boolean.TRUE.equals(redis.delete(PREFIX + jti));
    }

    public void revoke(String jti) {
        redis.delete(PREFIX + jti);
    }

    /**
     * 立即注销账号时撤销该用户全部 refresh_token。
     * 使用 SCAN 分批遍历，避免 KEYS 阻塞 Redis。
     */
    public int revokeAllForUser(long userId) {
        Set<String> keys = new HashSet<>();
        ScanOptions options = ScanOptions.scanOptions().match(PREFIX + "*").count(100).build();
        try (Cursor<String> cursor = redis.scan(options)) {
            while (cursor.hasNext()) {
                keys.add(cursor.next());
            }
        }
        if (keys.isEmpty()) {
            return 0;
        }
        String expected = Long.toString(userId);
        int revoked = 0;
        for (String key : keys) {
            String value = redis.opsForValue().get(key);
            if (expected.equals(value) && Boolean.TRUE.equals(redis.delete(key))) {
                revoked++;
            }
        }
        return revoked;
    }
}
