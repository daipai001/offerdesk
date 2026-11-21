package com.offerdesk.module.admin.auth.service.impl;

import com.offerdesk.module.admin.auth.service.AdminAuthService;

import com.offerdesk.module.admin.admins.domain.entity.AdminUserEntity;
import com.offerdesk.module.admin.admins.mapper.AdminUserMapper;
import com.offerdesk.module.admin.auth.security.AdminContext;
import com.offerdesk.module.admin.auth.security.AdminTokenService;
import com.offerdesk.module.admin.auth.security.MfaSecretCipher;
import com.offerdesk.module.admin.auth.security.TotpService;
import com.offerdesk.module.admin.auth.domain.vo.AdminMfaSetupVO;
import com.offerdesk.module.admin.auth.domain.vo.AdminProfileVO;
import com.offerdesk.common.api.BizException;
import com.offerdesk.common.api.ErrorCode;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.offerdesk.module.admin.auth.domain.vo.AdminLoginResult;
import com.offerdesk.module.admin.audit.service.AdminAuditService;
import com.offerdesk.module.admin.auth.service.AdminSessionService;

/**
 * 管理端登录与身份查询。
 *
 * <p>三条安全约定：
 * <ol>
 *   <li>口令只比对 BCrypt 哈希，永不回显、不落日志；</li>
 *   <li>「邮箱不存在」和「口令错误」返回同一句提示，避免枚举管理员账号；</li>
 *   <li>连续失败到阈值即锁定一段时间，阈值判定放在 SQL 的同一句 UPDATE 里，避免并发绕过。</li>
 * </ol>
 *
 * <p>MFA 走两步：口令通过后若已绑定 TOTP，则不建会话、不发令牌，只给一张 5 分钟的
 * mfa_ticket；第二步校验动态码通过后才建会话。这样「只偷到口令」拿不到任何有效令牌。
 */
@Service
public class AdminAuthServiceImpl implements AdminAuthService {

    /** 连续失败多少次后锁定。 */
    private static final int MAX_FAILED_ATTEMPTS = 5;
    /** 锁定时长。 */
    private static final Duration LOCK_DURATION = Duration.ofMinutes(15);
    /** 统一的凭证错误提示。 */
    private static final String CREDENTIAL_MESSAGE = "邮箱或口令不正确";
    /** 暂存待绑定密钥的 Redis 前缀。 */
    private static final String MFA_SETUP_PREFIX = "admin:mfa:setup:";
    /** 待绑定密钥的存活时间：足够用户打开 App 输入，过期需重新生成。 */
    private static final Duration MFA_SETUP_TTL = Duration.ofMinutes(10);
    /** MFA 票据登记前缀：成功验证后删除，保证同一票据只能换一次令牌。 */
    private static final String MFA_TICKET_PREFIX = "admin:mfa:ticket:";
    private static final String ISSUER = "OfferDesk";

    private final AdminUserMapper adminUserMapper;
    private final AdminTokenService adminTokenService;
    private final AdminSessionService adminSessionService;
    private final AdminAuditService adminAuditService;
    private final TotpService totpService;
    private final MfaSecretCipher mfaSecretCipher;
    private final StringRedisTemplate redis;
    private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder();
    /** 账号不存在时也执行一次 BCrypt，避免通过响应时间枚举管理员邮箱。 */
    private static final String DUMMY_PASSWORD_HASH = new BCryptPasswordEncoder()
            .encode("offerdesk-dummy-password-for-timing");

    private static final Logger log = LoggerFactory.getLogger(AdminAuthService.class);

    public AdminAuthServiceImpl(AdminUserMapper adminUserMapper, AdminTokenService adminTokenService,
            AdminSessionService adminSessionService, AdminAuditService adminAuditService,
            TotpService totpService, MfaSecretCipher mfaSecretCipher, StringRedisTemplate redis) {
        this.adminUserMapper = adminUserMapper;
        this.adminTokenService = adminTokenService;
        this.adminSessionService = adminSessionService;
        this.adminAuditService = adminAuditService;
        this.totpService = totpService;
        this.mfaSecretCipher = mfaSecretCipher;
        this.redis = redis;
    }

    /**
     * 第一步：校验口令。
     *
     * <p>时间统一取 UTC：Hikari 连接把会话时区固定为 UTC（connection-init-sql），
     * 若这里用服务器本地时间写入 last_login_at / locked_until，会出现 8 小时时差，
     * 管理端列表展示的「最近登录」也会错位。
     */
    public AdminLoginResult login(String email, String password, String ip) {
        AdminUserEntity admin = adminUserMapper.findByEmail(email);
        if (admin == null || admin.passwordHash == null) {
            // 不存在账号也跑一次 BCrypt，避免响应时间差被用来枚举邮箱。
            passwordEncoder.matches(password == null ? "" : password, DUMMY_PASSWORD_HASH);
            auditAuth(null, "ADMIN_LOGIN", "FAILED", email, "ACCOUNT_NOT_FOUND", ip);
            throw new BizException(ErrorCode.UNAUTHORIZED, CREDENTIAL_MESSAGE);
        }
        boolean passwordMatches = passwordEncoder.matches(password == null ? "" : password, admin.passwordHash);
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        if (!"ACTIVE".equals(admin.status)) {
            // 未通过口令校验前不回显账号状态，避免枚举；具体原因只写进审计
            auditAuth(admin.id, "ADMIN_LOGIN", "FAILED", email, "ACCOUNT_DISABLED", ip);
            throw new BizException(ErrorCode.UNAUTHORIZED, CREDENTIAL_MESSAGE);
        }
        if (admin.lockedUntil != null && admin.lockedUntil.isAfter(now)) {
            auditAuth(admin.id, "ADMIN_LOGIN", "FAILED", email, "ACCOUNT_LOCKED", ip);
            throw new BizException(ErrorCode.UNAUTHORIZED, CREDENTIAL_MESSAGE);
        }
        if (!passwordMatches) {
            adminUserMapper.markLoginFailure(admin.id, MAX_FAILED_ATTEMPTS, now.plus(LOCK_DURATION));
            auditAuth(admin.id, "ADMIN_LOGIN", "FAILED", email, "BAD_PASSWORD", ip);
            throw new BizException(ErrorCode.UNAUTHORIZED, CREDENTIAL_MESSAGE);
        }
        if (Boolean.TRUE.equals(admin.mfaEnabled)) {
            // 第二因素还没过：不发任何令牌，失败计数也留到第二步再清零；
            // 票据 jti 登记到 Redis，成功验证后立即删除，避免同一票据被重放
            AdminTokenService.MfaTicket ticket = adminTokenService.issueMfaTicket(admin.id);
            redis.opsForValue().set(MFA_TICKET_PREFIX + ticket.ticketId(), "1",
                    Duration.ofSeconds(AdminTokenService.MFA_TICKET_TTL_SECONDS));
            return AdminLoginResult.mfaChallenge(ticket.ticket());
        }
        adminUserMapper.markLoginSuccess(admin.id, now);
        AdminSessionService.Issued session = adminSessionService.create(admin.id, ip);
        AdminTokenService.Issued issued = adminTokenService.issue(admin.id, admin.email, session.sessionId());
        auditAuth(admin.id, "ADMIN_LOGIN", "SUCCESS", email, null, ip);
        return new AdminLoginResult(issued, session.refreshToken(), profile(admin), false, null);
    }

    /**
     * 第二步：用 mfa_ticket + 动态码换正式令牌。
     * 动态码错误计入登录失败次数，连续错 5 次与口令错误一样锁 15 分钟。
     */
    public AdminLoginResult verifyMfa(String mfaTicket, String code, String ip) {
        AdminTokenService.MfaTicket ticket = adminTokenService.parseMfaTicket(mfaTicket);
        long adminId = ticket.adminId();
        AdminUserEntity admin = adminUserMapper.findById(adminId);
        if (admin == null || admin.passwordHash == null) {
            auditAuth(null, "ADMIN_LOGIN_MFA", "FAILED", null, "ACCOUNT_NOT_FOUND", ip);
            throw new BizException(ErrorCode.UNAUTHORIZED, CREDENTIAL_MESSAGE);
        }
        if (!"ACTIVE".equals(admin.status)) {
            auditAuth(admin.id, "ADMIN_LOGIN_MFA", "FAILED", admin.email, "ACCOUNT_DISABLED", ip);
            throw new BizException(ErrorCode.UNAUTHORIZED, CREDENTIAL_MESSAGE);
        }
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        if (admin.lockedUntil != null && admin.lockedUntil.isAfter(now)) {
            auditAuth(admin.id, "ADMIN_LOGIN_MFA", "FAILED", admin.email, "ACCOUNT_LOCKED", ip);
            throw new BizException(ErrorCode.UNAUTHORIZED, CREDENTIAL_MESSAGE);
        }
        if (!Boolean.TRUE.equals(admin.mfaEnabled)) {
            throw new BizException(ErrorCode.UNAUTHORIZED, "该账号未开启 MFA，请重新登录");
        }
        String secret = mfaSecretCipher.decrypt(admin.mfaSecretRef);
        if (secret == null) {
            // 密钥轮换或数据损坏：不按「验证码错误」计数，直接提示走重置流程
            throw new BizException(ErrorCode.FORBIDDEN,
                    "MFA 密钥不可用（可能已轮换管理端密钥），请联系其他管理员重置 MFA");
        }
        if (!totpService.verify(secret, code)) {
            adminUserMapper.markLoginFailure(admin.id, MAX_FAILED_ATTEMPTS, now.plus(LOCK_DURATION));
            auditAuth(admin.id, "ADMIN_LOGIN_MFA", "FAILED", admin.email, "BAD_MFA_CODE", ip);
            throw new BizException(ErrorCode.UNAUTHORIZED, "验证码不正确，请重新输入");
        }
        // 单次消费：只有验证码正确后才作废票据，输错一次不影响重试
        Boolean consumed = redis.delete(MFA_TICKET_PREFIX + ticket.ticketId());
        if (!Boolean.TRUE.equals(consumed)) {
            throw new BizException(ErrorCode.UNAUTHORIZED, "该验证票据已使用或已过期，请重新登录");
        }
        adminUserMapper.markLoginSuccess(admin.id, now);
        AdminSessionService.Issued session = adminSessionService.create(admin.id, ip);
        AdminTokenService.Issued issued = adminTokenService.issue(admin.id, admin.email, session.sessionId());
        auditAuth(admin.id, "ADMIN_LOGIN_MFA", "SUCCESS", admin.email, null, ip);
        return new AdminLoginResult(issued, session.refreshToken(), profile(admin), false, null);
    }

    /**
     * 刷新：轮换 refresh 并签发新的 access 令牌。
     * 账号在刷新期间被禁用或删除时，会话一并吊销。
     */
    public AdminLoginResult refresh(String refreshToken, String ip) {
        AdminSessionService.Rotated rotated = adminSessionService.rotate(refreshToken, ip);
        AdminUserEntity admin = adminUserMapper.findById(rotated.adminId());
        if (admin == null || !"ACTIVE".equals(admin.status)) {
            adminSessionService.revokeAll(rotated.adminId());
            // 只记失败：正常续期每 2 小时一次，全部落库会把审计表淹掉
            auditAuth(rotated.adminId(), "ADMIN_TOKEN_REFRESH", "FAILED", null, "ACCOUNT_DISABLED", ip);
            throw new BizException(ErrorCode.FORBIDDEN, "该管理员账号已被禁用，请联系安全管理员");
        }
        AdminTokenService.Issued issued = adminTokenService.issue(admin.id, admin.email, rotated.sessionId());
        return new AdminLoginResult(issued, rotated.refreshToken(), profile(admin), false, null);
    }

    /** 退出登录：吊销当前会话，已签发的 access 令牌下一次请求即失效。 */
    public void logout(String ip) {
        long sessionId = AdminContext.requireSessionId();
        adminSessionService.revoke(sessionId);
        auditAuth(AdminContext.currentAdminId(), "ADMIN_LOGOUT", "SUCCESS",
                AdminContext.currentEmail(), null, ip);
    }

    /**
     * 登录链路审计：口令、票据、验证码都不进 meta，只记邮箱与失败原因。
     * 登录阶段还没有 AdminContext，操作者由这里显式传入（否则审计列表会把本人显示成「已删除」）；
     * 账号不存在时操作者为 null，只能靠 meta.email 回溯。
     * 审计写失败只告警，不拦住登录 —— 登录是只读动作，没有业务改动会因此丢失。
     */
    private void auditAuth(Long adminId, String action, String result, String email, String detail, String ip) {
        try {
            Map<String, Object> meta = new LinkedHashMap<>();
            if (email != null) {
                meta.put("email", email);
            }
            if (detail != null) {
                meta.put("detail", detail);
            }
            adminAuditService.logAuth(adminId, null, action, "ADMIN", adminId, result,
                    meta.isEmpty() ? null : meta, ip);
        } catch (RuntimeException ex) {
            log.warn("admin auth audit failed: action={} result={}", action, result, ex);
        }
    }

    /** 按 id 读当前管理员信息，供 /admin/me 使用。 */
    public AdminProfileVO profileOf(long adminId) {
        AdminUserEntity admin = adminUserMapper.findById(adminId);
        if (admin == null || !"ACTIVE".equals(admin.status)) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        return profile(admin);
    }

    // ------------------------------------------------------------------ MFA

    /**
     * 生成待绑定的 TOTP 密钥（10 分钟内有效）。
     * 此时还没有落库：用户要用 App 输一次动态码证明密钥真的绑定成功，才走 enable。
     */
    public AdminMfaSetupVO setupMfa() {
        AdminUserEntity admin = requireActiveSelf();
        if (Boolean.TRUE.equals(admin.mfaEnabled)) {
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION, "MFA 已开启，如需更换请先关闭再重新绑定");
        }
        String secret = totpService.newSecret();
        redis.opsForValue().set(MFA_SETUP_PREFIX + admin.id, mfaSecretCipher.encrypt(secret), MFA_SETUP_TTL);
        return new AdminMfaSetupVO(secret, totpService.otpauthUrl(ISSUER, admin.email, secret),
                MFA_SETUP_TTL.toSeconds());
    }

    /** 确认绑定：校验暂存密钥 + 动态码，通过后写入加密密钥并开启 MFA。 */
    @Transactional
    public AdminProfileVO enableMfa(String code, String ip) {
        AdminUserEntity admin = requireActiveSelf();
        if (Boolean.TRUE.equals(admin.mfaEnabled)) {
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION, "MFA 已开启");
        }
        String stored = redis.opsForValue().get(MFA_SETUP_PREFIX + admin.id);
        String secret = mfaSecretCipher.decrypt(stored);
        if (secret == null) {
            throw new BizException(ErrorCode.INVALID_PARAM, "密钥已过期，请重新生成后再绑定");
        }
        if (!totpService.verify(secret, code)) {
            throw new BizException(ErrorCode.INVALID_PARAM, "验证码不正确，请确认手机时间是否准确");
        }
        adminUserMapper.updateMfa(admin.id, true, mfaSecretCipher.encrypt(secret));
        adminAuditService.log(null, "ADMIN_MFA_ENABLE", "ADMIN", admin.id, "SUCCESS", null, ip);
        redis.delete(MFA_SETUP_PREFIX + admin.id);
        return profile(adminUserMapper.findById(admin.id));
    }

    /**
     * 关闭 MFA：要求再验一次口令，并吊销该管理员全部会话。
     * 关闭后必须重新登录，保证「刚关掉第二因素」这个动作不会继续沿用旧令牌。
     */
    @Transactional
    public void disableMfa(String password, String ip) {
        AdminUserEntity admin = requireActiveSelf();
        if (!Boolean.TRUE.equals(admin.mfaEnabled)) {
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION, "该账号未开启 MFA");
        }
        if (!passwordEncoder.matches(password, admin.passwordHash)) {
            throw new BizException(ErrorCode.UNAUTHORIZED, "口令不正确");
        }
        adminUserMapper.updateMfa(admin.id, false, null);
        adminSessionService.revokeAll(admin.id);
        adminAuditService.log(null, "ADMIN_MFA_DISABLE", "ADMIN", admin.id, "SUCCESS",
                Map.of("self", true), ip);
    }

    private AdminUserEntity requireActiveSelf() {
        long adminId = AdminContext.requireAdminId();
        AdminUserEntity admin = adminUserMapper.findById(adminId);
        if (admin == null || !"ACTIVE".equals(admin.status)) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        return admin;
    }

    private AdminProfileVO profile(AdminUserEntity admin) {
        return new AdminProfileVO(
                Long.toString(admin.id),
                admin.email,
                admin.displayName,
                adminUserMapper.findRoleCodes(admin.id),
                adminUserMapper.findPermissionCodes(admin.id),
                Boolean.TRUE.equals(admin.mfaEnabled));
    }


}
