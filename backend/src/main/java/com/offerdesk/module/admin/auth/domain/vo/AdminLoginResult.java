package com.offerdesk.module.admin.auth.domain.vo;

import com.offerdesk.module.admin.auth.security.AdminTokenService;

/** 管理端登录结果；MFA 未完成时只返回 ticket。 */
public record AdminLoginResult(AdminTokenService.Issued token, String refreshToken,
        AdminProfileVO profile, boolean mfaRequired, String mfaTicket) {

    public static AdminLoginResult mfaChallenge(String mfaTicket) {
        return new AdminLoginResult(null, null, null, true, mfaTicket);
    }
}
