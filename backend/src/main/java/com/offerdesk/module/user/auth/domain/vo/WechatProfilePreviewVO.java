package com.offerdesk.module.user.auth.domain.vo;

/**
 * 登录弹层回显资料。exists=false 表示该微信用户还没有账号；
 * 不返回 openid、令牌或任何其他账号信息。
 */
public record WechatProfilePreviewVO(
        boolean exists,
        String nickname,
        String avatarUrl) {
}
