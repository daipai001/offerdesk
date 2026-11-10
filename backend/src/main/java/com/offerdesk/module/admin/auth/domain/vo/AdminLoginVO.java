package com.offerdesk.module.admin.auth.domain.vo;

/**
 * 管理端登录 / 刷新结果。
 *
 * <p>两种形态：
 * <ul>
 *   <li>登录成功：access 令牌 + refresh 令牌 + 当前管理员信息；</li>
 *   <li>该账号开了 MFA：只返回 mfa_required=true 与 5 分钟的 mfa_ticket，
 *       口令通过但还没建会话，必须再调 /admin/auth/mfa/verify 换令牌。</li>
 * </ul>
 * 未返回的字段为 null，Jackson 的 non_null 策略会把它们从 JSON 里去掉。
 */
public record AdminLoginVO(String accessToken, String refreshToken, Long expiresIn,
        AdminProfileVO profile, Boolean mfaRequired, String mfaTicket) {

    public static AdminLoginVO mfaChallenge(String mfaTicket) {
        return new AdminLoginVO(null, null, null, null, true, mfaTicket);
    }
}
