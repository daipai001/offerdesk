package com.offerdesk.module.user.auth.service.impl;

import com.offerdesk.module.user.auth.service.AuthService;

import com.offerdesk.common.api.BizException;
import com.offerdesk.common.api.ErrorCode;
import com.offerdesk.module.user.account.domain.entity.UserEntity;
import com.offerdesk.common.integration.wechat.WeChatClient;
import com.offerdesk.module.user.account.mapper.UserMapper;
import com.offerdesk.module.user.auth.security.JwtService;
import com.offerdesk.module.user.auth.domain.vo.WechatProfilePreviewVO;
import java.util.Arrays;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import com.offerdesk.module.user.auth.domain.vo.AuthLoginResult;

/**
 * 微信登录服务：换取身份、创建用户并更新协议版本。
 */
@Service
public class AuthServiceImpl implements AuthService {

    private static final String DEFAULT_NICKNAME = "体验用户";

    private final UserMapper userMapper;
    private final JwtService jwtService;
    private final WeChatClient weChatClient;
    private final boolean mockLogin;

    public AuthServiceImpl(UserMapper userMapper, JwtService jwtService, WeChatClient weChatClient,
            @Value("${offerdesk.wechat.mock-login:false}") boolean mockLogin,
            Environment environment) {
        this.userMapper = userMapper;
        this.jwtService = jwtService;
        this.weChatClient = weChatClient;
        this.mockLogin = mockLogin;
        boolean localLike = Arrays.stream(environment.getActiveProfiles())
                .anyMatch(profile -> "local".equals(profile) || "dev".equals(profile) || "test".equals(profile));
        if (mockLogin && !localLike) {
            throw new IllegalStateException(
                    "WECHAT_MOCK_LOGIN=true 只允许在 local/dev/test profile 下使用");
        }
    }

    /**
     * 微信登录：真实模式用 code 换取 openid，首次登录自动建用户；
     * mock 模式只用于本地联调，openid 固定为 code 本身。
     */
    public AuthLoginResult login(String code, String agreementVersion) {
        WeChatClient.WechatSession session = resolveSession(code);
        String openid = session.openid();
        String unionid = session.unionid();

        UserEntity user = userMapper.findByOpenid(openid);
        if (user == null) {
            user = new UserEntity();
            user.openid = openid;
            user.unionid = unionid;
            user.nickname = DEFAULT_NICKNAME;
            user.status = "ACTIVE";
            user.agreementVersion = agreementVersion;
            // 新账号默认开启外部 AI 解析；登录页隐私说明已告知，可在「我的」随时关闭。
            user.aiConsent = true;
            try {
                userMapper.insert(user);
            } catch (DuplicateKeyException ex) {
                user = userMapper.findByOpenid(openid);
            }
        }
        if (user == null) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "用户创建失败");
        }
        if (user == null || (!"ACTIVE".equals(user.status) && !"PENDING_DELETE".equals(user.status))) {
            throw new BizException(ErrorCode.UNAUTHORIZED, "账号已被禁用，请联系管理员");
        }

        if (!agreementVersion.equals(user.agreementVersion)) {
            userMapper.updateAgreement(user.id, agreementVersion);
            user.agreementVersion = agreementVersion;
        }

        return new AuthLoginResult(jwtService.issue(user.id), user);
    }

    /**
     * 登录前回显资料：用 code 换 openid 后只查已有用户，不建账号、不发令牌。
     * 新手机没有本地缓存时，登录弹层也能直接显示数据库里的昵称和头像。
     */
    public WechatProfilePreviewVO preview(String code) {
        String openid = resolveSession(code).openid();
        UserEntity user = userMapper.findByOpenid(openid);
        if (user == null) {
            return new WechatProfilePreviewVO(false, null, null);
        }
        return new WechatProfilePreviewVO(true, user.nickname, user.avatarUrl);
    }

    /** 只解析微信 code 对应的 openid，不创建/更新用户；供注销二次认证使用。 */
    public String resolveOpenid(String code) {
        return resolveSession(code).openid();
    }

    private WeChatClient.WechatSession resolveSession(String code) {
        if (mockLogin) {
            String openid = code.startsWith("mock_") ? code : "mock_" + code;
            return new WeChatClient.WechatSession(openid, null, null, null, null);
        }
        return weChatClient.code2Session(code);
    }

    /** 刷新令牌：旧 refresh_token 立即失效，返回新的一对令牌。 */
    public JwtService.TokenPair refresh(String refreshToken) {
        long userId = jwtService.refreshSubject(refreshToken);
        UserEntity user = userMapper.findById(userId);
        if (user == null || (!"ACTIVE".equals(user.status) && !"PENDING_DELETE".equals(user.status))) {
            throw new BizException(ErrorCode.UNAUTHORIZED, "账号已被禁用，请联系管理员");
        }
        return jwtService.rotate(refreshToken);
    }

    /** 退出登录：撤销 refresh_token；令牌已失效也视为退出成功。 */
    public void logout(String refreshToken) {
        try {
            jwtService.revokeRefresh(refreshToken);
        } catch (BizException ignored) {
            // 客户端仍然会清除本地令牌，不需要把失效令牌当成错误。
        }
    }

}
