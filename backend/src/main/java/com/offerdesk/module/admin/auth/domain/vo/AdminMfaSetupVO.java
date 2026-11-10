package com.offerdesk.module.admin.auth.domain.vo;

/**
 * 绑定 MFA 的准备工作：返回 Base32 密钥与 otpauth 链接。
 *
 * <p>前端不引二维码库，直接把密钥展示给用户手输进 Authenticator；
 * 密钥只在服务端暂存 10 分钟，用户输一次动态码验证通过后才会真正落库。
 */
public record AdminMfaSetupVO(String secret, String otpauthUrl, long expiresIn) {
}
