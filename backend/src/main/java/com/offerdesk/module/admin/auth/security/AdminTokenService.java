package com.offerdesk.module.admin.auth.security;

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
import com.offerdesk.module.user.auth.security.JwtService;

/**
 * 管理端令牌签发与校验。
 *
 * <p>刻意不复用用户端的 JwtService，理由有三条，都是为了「拿小程序令牌打不进管理端」：
 * <ol>
 *   <li>独立密钥：两边密钥相同的话，用户端令牌伪造风险会直接传导到管理端；</li>
 *   <li>独立 claim 类型：typ=admin，用户端 typ=access，解析时互相拒收；</li>
 *   <li>独立 TTL：管理端会话更短，减小令牌泄露的窗口。</li>
 * </ol>
 * 启动时会校验两把密钥不相等，配错直接启动失败，而不是运行期才暴露越权。
 */
@Service
public class AdminTokenService {

    /** 管理端令牌类型；用户端是 access / refresh，两者互不承认。 */
    private static final String TYPE_ADMIN = "admin";
    /** MFA 第二步的临时票据：只证明「口令已通过」，不能用来访问任何业务接口。 */
    private static final String TYPE_MFA = "mfa";
    /** 票据有效期：够用户打开 Authenticator 输码，又不至于长期可重放。 */
    public static final long MFA_TICKET_TTL_SECONDS = 300;

    private final SecretKey key;
    private final long ttlSeconds;

    public AdminTokenService(@Value("${offerdesk.admin.jwt.secret}") String secret,
            @Value("${offerdesk.admin.jwt.ttl-seconds}") long ttlSeconds,
            @Value("${offerdesk.jwt.secret}") String userSecret) {
        SecretValidation.rejectPlaceholder(secret, "offerdesk.admin.jwt.secret");
        SecretValidation.rejectPlaceholder(userSecret, "offerdesk.jwt.secret");
        byte[] secretBytes = secret == null ? new byte[0] : secret.getBytes(StandardCharsets.UTF_8);
        if (secretBytes.length < 32) {
            throw new IllegalStateException(
                    "offerdesk.admin.jwt.secret 至少需要 32 字节，请在 config/application-local.yml 中配置");
        }
        if (secret.equals(userSecret)) {
            throw new IllegalStateException(
                    "管理端密钥不能与小程序用户端密钥相同，否则用户端令牌可以打进 /admin/**");
        }
        this.key = Keys.hmacShaKeyFor(secretBytes);
        this.ttlSeconds = ttlSeconds;
    }

    /**
     * 签发管理端 access_token；sid 指向 admin_sessions.id，拦截器靠它做即时吊销。
     */
    public Issued issue(long adminId, String email, long sessionId) {
        Instant now = Instant.now();
        String token = Jwts.builder()
                .subject(Long.toString(adminId))
                .id(UUID.randomUUID().toString())
                .claim("typ", TYPE_ADMIN)
                .claim("email", email)
                .claim("sid", sessionId)
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusSeconds(ttlSeconds)))
                .signWith(key)
                .compact();
        return new Issued(token, ttlSeconds);
    }

    /**
     * 签发 MFA 票据：口令正确但还没过第二因素时使用，5 分钟有效。
     * 票据和 access 令牌用同一把密钥签名，但 typ=mfa，所以拿票据调业务接口会被 parse() 拒收。
     * 返回 ticketId 供服务端在 Redis 里登记，成功验证后立即作废（单次消费）。
     */
    public MfaTicket issueMfaTicket(long adminId) {
        Instant now = Instant.now();
        String ticketId = UUID.randomUUID().toString();
        String ticket = Jwts.builder()
                .subject(Long.toString(adminId))
                .id(ticketId)
                .claim("typ", TYPE_MFA)
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusSeconds(MFA_TICKET_TTL_SECONDS)))
                .signWith(key)
                .compact();
        return new MfaTicket(ticket, ticketId, adminId);
    }

    /** 校验 MFA 票据并取回管理员 id 与票据 id；过期、签名错误或类型不符一律 401。 */
    public MfaTicket parseMfaTicket(String ticket) {
        try {
            Claims claims = Jwts.parser().verifyWith(key).build()
                    .parseSignedClaims(ticket).getPayload();
            if (!TYPE_MFA.equals(claims.get("typ", String.class))) {
                throw new BizException(ErrorCode.UNAUTHORIZED);
            }
            String ticketId = claims.getId();
            if (ticketId == null || ticketId.isBlank()) {
                throw new BizException(ErrorCode.UNAUTHORIZED);
            }
            return new MfaTicket(ticket, ticketId, Long.parseLong(claims.getSubject()));
        } catch (JwtException | IllegalArgumentException ex) {
            throw new BizException(ErrorCode.UNAUTHORIZED, "验证已超时，请重新登录");
        }
    }

    /** MFA 票据：原文、jti（用于单次消费）与管理员 id。 */
    public record MfaTicket(String ticket, String ticketId, long adminId) {
    }

    /** 读取 access 令牌里的会话 id；缺失或类型不符按未登录处理。 */
    public long sessionId(Claims claims) {
        Object value = claims.get("sid");
        if (value instanceof Number number) {
            return number.longValue();
        }
        throw new BizException(ErrorCode.UNAUTHORIZED);
    }

    /** 校验管理端令牌；类型不符、过期或签名错误一律按未登录处理。 */
    public Claims parse(String token) {
        try {
            Claims claims = Jwts.parser().verifyWith(key).build()
                    .parseSignedClaims(token).getPayload();
            if (!TYPE_ADMIN.equals(claims.get("typ", String.class))) {
                throw new BizException(ErrorCode.UNAUTHORIZED);
            }
            return claims;
        } catch (JwtException | IllegalArgumentException ex) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
    }

    public record Issued(String accessToken, long expiresIn) {
    }
}