package com.offerdesk.module.admin.auth.domain.entity;

import java.time.LocalDateTime;

/**
 * 管理端会话行（admin_sessions，表结构见 schema-v1.9-admin.sql）。
 *
 * <p>一条会话对应一次登录：refresh 令牌只存 SHA-256 哈希，轮换后旧哈希立即失效。
 * 禁用账号、重置口令或退出登录都会写 revoked_at，access 令牌在下一次请求就被拦截器拒绝。
 */
public class AdminSessionEntity {

    public long id;
    public long adminId;
    /** SHA-256(refresh_token) 十六进制，绝不存明文；对应 refresh_token_hash。 */
    public String refreshHash;
    /** 建会话时间；对应 created_at。 */
    public LocalDateTime issuedAt;
    public LocalDateTime expiresAt;
    public LocalDateTime revokedAt;
    public String ip;
}
