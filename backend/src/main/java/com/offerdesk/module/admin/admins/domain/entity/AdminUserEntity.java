package com.offerdesk.module.admin.admins.domain.entity;

import java.time.LocalDateTime;
import com.offerdesk.module.admin.auth.security.MfaSecretCipher;

/**
 * admin_users 表行映射。
 *
 * <p>管理端与用户端是两套账号体系：这张表不复用 users，管理员也不是「用户」，
 * 两者的令牌、拦截器和错误码都各自独立。
 */
public class AdminUserEntity {

    public Long id;
    public String email;
    /** BCrypt 哈希，绝不存明文；对外一律不返回。 */
    public String passwordHash;
    public String displayName;
    /** ACTIVE / DISABLED，禁用即立刻失去登录与新令牌能力。 */
    public String status;
    public Boolean mfaEnabled;
    /** MFA 密钥密文（AES-GCM，见 MfaSecretCipher）；未绑定为 null，对外绝不返回。 */
    public String mfaSecretRef;
    /** 连续登录失败次数，成功登录后归零。 */
    public Integer failedLoginCount;
    /** 锁定到期时间；为空表示未锁定。 */
    public LocalDateTime lockedUntil;
    public LocalDateTime lastLoginAt;
}