package com.offerdesk.module.admin.auth.service;

import com.offerdesk.module.admin.auth.domain.entity.AdminSessionEntity;
import com.offerdesk.module.admin.auth.mapper.AdminSessionMapper;
import com.offerdesk.common.api.BizException;
import com.offerdesk.common.api.ErrorCode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Base64;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * 管理端会话：创建、refresh 轮换、吊销。
 *
 * <p>三条硬约束：
 * <ol>
 *   <li>refresh 令牌是 32 字节随机串，库里只存 SHA-256 哈希，泄露数据库也换不到令牌；</li>
 *   <li>每次 refresh 都轮换：旧令牌只能成功用一次，并发重放按 401 处理；</li>
 *   <li>吊销按会话生效：退出登录吊销当前会话，禁用账号 / 重置口令 / 删除账号吊销该管理员全部会话。</li>
 * </ol>
 *
 * <p>access 令牌本身仍是无状态 JWT，但带 sid 声明；拦截器每次请求校验会话是否未吊销，
 * 因此「吊销立即生效」不依赖 access 令牌过期。
 */
@Service
public class AdminSessionService {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final AdminSessionMapper adminSessionMapper;
    private final long refreshTtlSeconds;

    public AdminSessionService(AdminSessionMapper adminSessionMapper,
            @Value("${offerdesk.admin.jwt.refresh-ttl-seconds:2592000}") long refreshTtlSeconds) {
        this.adminSessionMapper = adminSessionMapper;
        this.refreshTtlSeconds = refreshTtlSeconds;
    }

    /** 登录成功：为这次登录创建会话，返回会话 id 与明文 refresh 令牌（只回给客户端一次）。 */
    public Issued create(long adminId, String ip) {
        String refreshToken = randomToken();
        AdminSessionEntity session = new AdminSessionEntity();
        session.adminId = adminId;
        session.refreshHash = sha256(refreshToken);
        session.expiresAt = LocalDateTime.now(ZoneOffset.UTC).plusSeconds(refreshTtlSeconds);
        session.ip = ip;
        adminSessionMapper.insert(session);
        return new Issued(session.id, refreshToken);
    }

    /**
     * 刷新：校验 refresh 未吊销、未过期，并轮换成新令牌。
     * 旧令牌被重放或已失效时一律 401，不做任何提示，避免探测。
     */
    public Rotated rotate(String refreshToken, String ip) {
        if (refreshToken == null || refreshToken.isBlank()) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        String oldHash = sha256(refreshToken.trim());
        AdminSessionEntity session = adminSessionMapper.findByRefreshHash(oldHash);
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        if (session == null || session.revokedAt != null || !session.expiresAt.isAfter(now)) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        String nextToken = randomToken();
        String nextHash = sha256(nextToken);
        if (adminSessionMapper.rotateRefresh(session.id, oldHash, nextHash, now) == 0) {
            // 并发重放：另一个请求已经用掉了这把 refresh
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        session.ip = ip;
        return new Rotated(session.id, session.adminId, nextToken);
    }

    /** 拦截器调用：会话必须存在、未吊销且未过期。 */
    public boolean active(long sessionId) {
        return adminSessionMapper.countActive(sessionId, LocalDateTime.now(ZoneOffset.UTC)) > 0;
    }

    public void revoke(long sessionId) {
        adminSessionMapper.revoke(sessionId, LocalDateTime.now(ZoneOffset.UTC));
    }

    public void revokeAll(long adminId) {
        adminSessionMapper.revokeAll(adminId, LocalDateTime.now(ZoneOffset.UTC));
    }

    private static String randomToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String sha256(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder builder = new StringBuilder(hash.length * 2);
            for (byte b : hash) {
                builder.append(Character.forDigit((b >> 4) & 0xF, 16));
                builder.append(Character.forDigit(b & 0xF, 16));
            }
            return builder.toString();
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 不可用", ex);
        }
    }

    public record Issued(long sessionId, String refreshToken) {
    }

    public record Rotated(long sessionId, long adminId, String refreshToken) {
    }
}
