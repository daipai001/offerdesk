package com.offerdesk.module.admin.auth.controller;

import com.offerdesk.module.admin.auth.domain.dto.AdminLoginRequest;
import com.offerdesk.module.admin.auth.domain.dto.AdminMfaCodeRequest;
import com.offerdesk.module.admin.auth.domain.dto.AdminMfaDisableRequest;
import com.offerdesk.module.admin.auth.domain.dto.AdminMfaVerifyRequest;
import com.offerdesk.module.admin.auth.domain.dto.AdminRefreshRequest;
import com.offerdesk.module.admin.auth.security.AdminContext;
import com.offerdesk.module.admin.auth.security.AdminTokenService;
import com.offerdesk.module.admin.auth.service.AdminAuthService;
import com.offerdesk.module.admin.auth.service.AdminCaptchaService;
import com.offerdesk.module.admin.auth.domain.vo.AdminCaptchaVO;
import com.offerdesk.module.admin.auth.domain.vo.AdminLoginVO;
import com.offerdesk.module.admin.auth.domain.vo.AdminMfaSetupVO;
import com.offerdesk.module.admin.auth.domain.vo.AdminProfileVO;
import com.offerdesk.common.api.OkVO;
import com.offerdesk.common.api.ApiResponse;
import com.offerdesk.common.api.BizException;
import com.offerdesk.common.api.ErrorCode;
import com.offerdesk.common.ratelimit.RateLimitService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.time.Duration;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.offerdesk.module.admin.auth.domain.vo.AdminLoginResult;

/**
 * 管理端认证接口，挂在 /admin/** 下（不带 /api/v1 前缀）。
 *
 * <p>路径与用户端刻意分开：schema 明确规定「用户端 bearer token 不能访问 /admin/*」，
 * 反过来也成立 —— 两个拦截器各管一段前缀，互不放行。
 *
 * <p>免认证的有四个：captcha（图形验证码）、login（口令）、refresh（refresh 令牌）、
 * mfa/verify（mfa_ticket）。其余接口都要管理端 access 令牌。
 */
@RestController
@RequestMapping("/admin/auth")
public class AdminAuthController {

    private final AdminAuthService adminAuthService;
    private final AdminCaptchaService adminCaptchaService;
    private final RateLimitService rateLimitService;

    public AdminAuthController(AdminAuthService adminAuthService, AdminCaptchaService adminCaptchaService,
            RateLimitService rateLimitService) {
        this.adminAuthService = adminAuthService;
        this.adminCaptchaService = adminCaptchaService;
        this.rateLimitService = rateLimitService;
    }

    /** 登录页的图形验证码：返回 data URL 图片，答案存 Redis 2 分钟且一次有效。 */
    @GetMapping("/captcha")
    public ApiResponse<AdminCaptchaVO> captcha(HttpServletRequest httpRequest) {
        rateLimitService.checkStrict("admin-captcha:" + httpRequest.getRemoteAddr(), 30, Duration.ofMinutes(1));
        return ApiResponse.ok(adminCaptchaService.issue());
    }

    @PostMapping("/login")
    public ApiResponse<AdminLoginVO> login(@Valid @RequestBody AdminLoginRequest request,
            HttpServletRequest httpRequest) {
        // 与用户端登录共用同一套限流组件，按来源地址限速，抵御口令爆破
        rateLimitService.checkStrict("admin-login:" + httpRequest.getRemoteAddr(), 10, Duration.ofMinutes(1));
        // 验证码先于口令校验：校验一次即作废，脚本重放同一张图拿不到第二次机会
        if (!adminCaptchaService.verify(request.captchaId(), request.captchaCode())) {
            throw new BizException(ErrorCode.INVALID_PARAM, "图形验证码不正确或已过期，请刷新后重试");
        }
        AdminLoginResult result = adminAuthService.login(request.email(), request.password(),
                httpRequest.getRemoteAddr());
        return ApiResponse.ok(loginVO(result));
    }

    /** 第二步：凭 mfa_ticket + 6 位动态码换令牌；票据 5 分钟有效，失败计入锁定计数。 */
    @PostMapping("/mfa/verify")
    public ApiResponse<AdminLoginVO> verifyMfa(@Valid @RequestBody AdminMfaVerifyRequest request,
            HttpServletRequest httpRequest) {
        rateLimitService.checkStrict("admin-mfa:" + httpRequest.getRemoteAddr(), 20, Duration.ofMinutes(1));
        AdminLoginResult result = adminAuthService.verifyMfa(request.mfaTicket(), request.code(),
                httpRequest.getRemoteAddr());
        return ApiResponse.ok(loginVO(result));
    }

    /** 生成待绑定的 TOTP 密钥（10 分钟有效），前端展示密钥让用户手输进 Authenticator。 */
    @PostMapping("/mfa/setup")
    public ApiResponse<AdminMfaSetupVO> setupMfa() {
        return ApiResponse.ok(adminAuthService.setupMfa());
    }

    /** 用一次动态码确认绑定，成功后才真正开启 MFA。 */
    @PostMapping("/mfa/enable")
    public ApiResponse<AdminProfileVO> enableMfa(@Valid @RequestBody AdminMfaCodeRequest request,
            HttpServletRequest httpRequest) {
        return ApiResponse.ok(adminAuthService.enableMfa(request.code(), httpRequest.getRemoteAddr()));
    }

    /** 关闭 MFA：再验一次口令，并吊销全部会话，需重新登录。 */
    @PostMapping("/mfa/disable")
    public ApiResponse<OkVO> disableMfa(@Valid @RequestBody AdminMfaDisableRequest request,
            HttpServletRequest httpRequest) {
        adminAuthService.disableMfa(request.password(), httpRequest.getRemoteAddr());
        return ApiResponse.ok(OkVO.success());
    }

    /** 用 refresh 令牌换新的 access + 轮换后的 refresh；refresh 只能成功使用一次。 */
    @PostMapping("/refresh")
    public ApiResponse<AdminLoginVO> refresh(@Valid @RequestBody AdminRefreshRequest request,
            HttpServletRequest httpRequest) {
        rateLimitService.checkStrict("admin-refresh:" + httpRequest.getRemoteAddr(), 30, Duration.ofMinutes(1));
        AdminLoginResult result = adminAuthService.refresh(request.refreshToken(),
                httpRequest.getRemoteAddr());
        return ApiResponse.ok(loginVO(result));
    }

    /** 退出登录：吊销当前会话，已签发的 access 令牌立刻失效。 */
    @PostMapping("/logout")
    public ApiResponse<OkVO> logout(HttpServletRequest httpRequest) {
        adminAuthService.logout(httpRequest.getRemoteAddr());
        return ApiResponse.ok(OkVO.success());
    }

    /** 当前登录管理员；前端刷新页面后用它恢复身份与权限。 */
    @GetMapping("/me")
    public ApiResponse<AdminProfileVO> me() {
        return ApiResponse.ok(adminAuthService.profileOf(AdminContext.requireAdminId()));
    }

    private static AdminLoginVO loginVO(AdminLoginResult result) {
        if (result.mfaRequired()) {
            return AdminLoginVO.mfaChallenge(result.mfaTicket());
        }
        AdminTokenService.Issued issued = result.token();
        return new AdminLoginVO(issued.accessToken(), result.refreshToken(), issued.expiresIn(),
                result.profile(), false, null);
    }
}
