package com.offerdesk.module.admin.auth.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 管理端登录请求（第一步）。
 *
 * <p>除邮箱与口令外必须带图形验证码：captcha_id 来自 GET /admin/auth/captcha，
 * captcha_code 是用户看图输入的 4 位字符；验证码一次有效，2 分钟过期。
 * 管理端不做注册、不做微信登录：第一个管理员由一次性初始化脚本写入。
 */
public record AdminLoginRequest(
        @NotBlank(message = "email 不能为空") String email,
        @NotBlank(message = "password 不能为空")
        @Size(max = 72, message = "password 过长") String password,
        @NotBlank(message = "captcha_id 不能为空")
        @Size(max = 64, message = "captcha_id 过长") String captchaId,
        @NotBlank(message = "captcha_code 不能为空")
        @Size(max = 8, message = "captcha_code 过长") String captchaCode) {
}
