package com.offerdesk.module.admin.auth.service;

import com.offerdesk.module.admin.auth.domain.vo.AdminLoginResult;
import com.offerdesk.module.admin.auth.domain.vo.AdminMfaSetupVO;
import com.offerdesk.module.admin.auth.domain.vo.AdminProfileVO;

public interface AdminAuthService {

    AdminLoginResult login(String email, String password, String ip);
    AdminLoginResult verifyMfa(String mfaTicket, String code, String ip);
    AdminLoginResult refresh(String refreshToken, String ip);
    void logout(String ip);
    AdminProfileVO profileOf(long adminId);
    AdminMfaSetupVO setupMfa();
    AdminProfileVO enableMfa(String code, String ip);
    void disableMfa(String password, String ip);
}
