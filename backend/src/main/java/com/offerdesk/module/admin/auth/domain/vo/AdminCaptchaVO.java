package com.offerdesk.module.admin.auth.domain.vo;

/**
 * 登录图形验证码。
 *
 * <p>image 是 data URL，前端可直接放进 img 的 src；
 * debugCode 只在本地 profile 返回，供自动化验证脚本使用，生产为 null 且不会出现在 JSON 里。
 */
public record AdminCaptchaVO(String captchaId, String image, String debugCode) {
}
