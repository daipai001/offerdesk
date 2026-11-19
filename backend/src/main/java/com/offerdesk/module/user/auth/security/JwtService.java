package com.offerdesk.module.user.auth.security;

import com.offerdesk.common.api.BizException;
import com.offerdesk.common.api.ErrorCode;
import com.offerdesk.common.security.SecretValidation;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;
import javax.crypto.SecretKey;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * JWT 签发与校验。access_token 2 小时，refresh_token 30 天并轮换。
 */
@Service
public class JwtService {

    private static final String TYPE_ACCESS = "access";
    private static final String TYPE_REFRESH = "refresh";
    private static final String TYPE_DELETE = "delete";
    /** 注销二次认证令牌有效期：只够用户完成一次删除操作。 */
    public static final long DELETION_TTL_SECONDS = 300;

    private final SecretKey key;
    private final long accessTtlSeconds;
    private final long refreshTtlSeconds;
    private final TokenStore tokenStore;

    public JwtService(@Value("${offerdesk.jwt.secret}") String secret,
            @Value("${offerdesk.jwt.access-ttl-seconds}") long accessTtlSeconds,
            @Value("${offerdesk.jwt.refresh-ttl-seconds}") long refreshTtlSeconds,
            TokenStore tokenStore) {
        SecretValidation.rejectPlaceholder(secret, "offerdesk.jwt.secret");
        byte[] secretBytes = secret == null ? new byte[0] : secret.getBytes(StandardCharsets.UTF_8);
        if (secretBytes.length < 32) {
            throw new IllegalStateException("offerdesk.jwt.secret 至少需要 32 字节，请通过 JWT_SECRET 环境变量注入");
        }
        this.key = Keys.hmacShaKeyFor(secretBytes);
        this.accessTtlSeconds = accessTtlSeconds;
        this.refreshTtlSeconds = refreshTtlSeconds;
        this.tokenStore = tokenStore;
    }

    /** 签发 access + refresh 双令牌，并把 refresh 的 jti 写入 Redis。 */
    public TokenPair issue(long userId) {
        String accessJti = UUID.randomUUID().toString();
        String refreshJti = UUID.randomUUID().toString();

        String accessToken = buildToken(userId, TYPE_ACCESS, accessJti, accessTtlSeconds);
        String refreshToken = buildToken(userId, TYPE_REFRESH, refreshJti, refreshTtlSeconds);
        tokenStore.saveRefresh(refreshJti, userId, refreshTtlSeconds);
        return new TokenPair(accessToken, refreshToken, accessTtlSeconds);
    }

    /** 校验 access_token 并返回 Claims；类型不符或过期都按未登录处理。 */
    public Claims parseAccessToken(String token) {
        return parse(token, TYPE_ACCESS);
    }

    /** 刷新令牌轮换：Redis 中 DEL 成功才视为消费成功，避免并发重放。 */
    /** 签发一次性注销二次认证令牌，不能用于任何普通业务接口。 */
    public DeletionToken issueDeletionToken(long userId) {
        String token = buildToken(userId, TYPE_DELETE, UUID.randomUUID().toString(), DELETION_TTL_SECONDS);
        return new DeletionToken(token, DELETION_TTL_SECONDS);
    }

    /** 校验注销令牌并返回 userId；类型不符/过期/伪造都会抛 UNAUTHORIZED。 */
    public long parseDeletionToken(String token) {
        Claims claims = parse(token, TYPE_DELETE);
        try {
            return Long.parseLong(claims.getSubject());
        } catch (NumberFormatException ex) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
    }

    /** 只解析 refresh_token 的 userId，不消费令牌；用于刷新前校验用户状态。 */
    public long refreshSubject(String refreshToken) {
        Claims claims = parse(refreshToken, TYPE_REFRESH);
        try {
            return Long.parseLong(claims.getSubject());
        } catch (NumberFormatException ex) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
    }

    public TokenPair rotate(String refreshToken) {
        Claims claims = parse(refreshToken, TYPE_REFRESH);
        String jti = claims.getId();
        if (jti == null || !tokenStore.consumeRefresh(jti)) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        return issue(Long.parseLong(claims.getSubject()));
    }

    /** 退出登录时撤销 refresh_token；access_token 依赖短期过期自然失效。 */
    public void revokeRefresh(String refreshToken) {
        Claims claims = parse(refreshToken, TYPE_REFRESH);
        if (claims.getId() != null) {
            tokenStore.revoke(claims.getId());
        }
    }

    private String buildToken(long userId, String type, String jti, long ttlSeconds) {
        Instant now = Instant.now();
        return Jwts.builder()
                .subject(Long.toString(userId))
                .id(jti)
                .claim("typ", type)
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusSeconds(ttlSeconds)))
                .signWith(key)
                .compact();
    }

    private Claims parse(String token, String expectedType) {
        try {
            Claims claims = Jwts.parser().verifyWith(key).build()
                    .parseSignedClaims(token).getPayload();
            if (!expectedType.equals(claims.get("typ", String.class))) {
                throw new BizException(ErrorCode.UNAUTHORIZED);
            }
            return claims;
        } catch (JwtException | IllegalArgumentException ex) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
    }

    public record TokenPair(String accessToken, String refreshToken, long expiresIn) {
    }

    public record DeletionToken(String token, long expiresIn) {
    }
}
