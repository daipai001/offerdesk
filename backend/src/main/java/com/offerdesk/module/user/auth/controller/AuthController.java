package com.offerdesk.module.user.auth.controller;

import com.offerdesk.common.api.ApiResponse;
import com.offerdesk.module.user.auth.domain.vo.AuthResponse;
import com.offerdesk.module.user.auth.domain.dto.RefreshRequest;
import com.offerdesk.module.user.auth.domain.vo.RefreshResponse;
import com.offerdesk.module.user.account.domain.vo.UserSummary;
import com.offerdesk.module.user.auth.domain.vo.WechatProfilePreviewVO;
import com.offerdesk.common.ratelimit.RateLimitService;
import com.offerdesk.module.user.auth.domain.dto.WechatLoginRequest;
import com.offerdesk.module.user.auth.domain.dto.WechatPreviewRequest;
import com.offerdesk.module.user.auth.security.JwtService;
import com.offerdesk.module.user.auth.service.AuthService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.time.Duration;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.offerdesk.module.user.auth.domain.vo.AuthLoginResult;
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
        rateLimitService.checkStrict("login:" + httpRequest.getRemoteAddr(), 20, Duration.ofMinutes(1));
        AuthLoginResult result = authService.login(request.code(), request.agreementVersion());
        JwtService.TokenPair tokens = result.tokens();
        return ApiResponse.ok(new AuthResponse(tokens.accessToken(), tokens.refreshToken(), tokens.expiresIn(),
                UserSummary.from(result.user())));
    }

    /**
     * 登录前资料预览：只回显已有用户的昵称/头像，不创建账号、不签发令牌。
     * 用于新手机首次登录时，登录弹层直接从数据库拿资料。
     */
    @Operation(summary = "登录前回显资料",
            description = "用微信 code 换 openid 后只查已有用户，返回昵称/头像；不创建账号、不签发令牌。")
    @PostMapping("/wechat/profile-preview")
    public ApiResponse<WechatProfilePreviewVO> preview(@Valid @RequestBody WechatPreviewRequest request,
            HttpServletRequest httpRequest) {
        rateLimitService.checkStrict("login-preview:" + httpRequest.getRemoteAddr(), 20, Duration.ofMinutes(1));
        return ApiResponse.ok(authService.preview(request.code()));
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
