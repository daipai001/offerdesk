package com.offerdesk.module.user.auth.service;

import com.offerdesk.module.user.auth.domain.vo.AuthLoginResult;
import com.offerdesk.module.user.auth.domain.vo.WechatProfilePreviewVO;
import com.offerdesk.module.user.auth.security.JwtService;

public interface AuthService {

    AuthLoginResult login(String code, String agreementVersion);
    WechatProfilePreviewVO preview(String code);
    String resolveOpenid(String code);
    JwtService.TokenPair refresh(String refreshToken);
    void logout(String refreshToken);
}
