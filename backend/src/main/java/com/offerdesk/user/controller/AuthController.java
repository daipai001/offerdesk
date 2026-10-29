package com.offerdesk.user.controller;

import com.offerdesk.common.api.ApiResponse;
import com.offerdesk.user.vo.AuthResponse;
import com.offerdesk.user.dto.RefreshRequest;
import com.offerdesk.user.vo.RefreshResponse;
import com.offerdesk.user.vo.UserSummary;
import com.offerdesk.common.ratelimit.RateLimitService;
import com.offerdesk.user.dto.WechatLoginRequest;
import com.offerdesk.user.security.JwtService;
import com.offerdesk.user.service.AuthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.time.Duration;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
/**
 * 认证接口：微信登录与 refresh_token 轮换。
 */
@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final AuthService authService;
    private final RateLimitService rateLimitService;

    public AuthController(AuthService authService, RateLimitService rateLimitService) {
        this.authService = authService;
        this.rateLimitService = rateLimitService;
    }

    @PostMapping("/wechat/login")
    public ApiResponse<AuthResponse> login(@Valid @RequestBody WechatLoginRequest request,
            HttpServletRequest httpRequest) {
        rateLimitService.check("login:" + httpRequest.getRemoteAddr(), 20, Duration.ofMinutes(1));
        AuthService.LoginResult result = authService.login(request.code(), request.agreementVersion());
        JwtService.TokenPair tokens = result.tokens();
        return ApiResponse.ok(new AuthResponse(tokens.accessToken(), tokens.refreshToken(), tokens.expiresIn(),
                UserSummary.from(result.user())));
    }

    @PostMapping("/refresh")
    public ApiResponse<RefreshResponse> refresh(@Valid @RequestBody RefreshRequest request) {
        JwtService.TokenPair tokens = authService.refresh(request.refreshToken());
        return ApiResponse.ok(new RefreshResponse(tokens.accessToken(), tokens.refreshToken(), tokens.expiresIn()));
    }

    /** 退出登录：撤销 refresh_token，access_token 依赖短期过期自然失效。 */
    @PostMapping("/logout")
    public ApiResponse<Void> logout(@Valid @RequestBody RefreshRequest request) {
        authService.logout(request.refreshToken());
        return ApiResponse.ok();
    }
}
