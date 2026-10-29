package com.offerdesk.admin.config;

import com.offerdesk.admin.security.AdminAuthInterceptor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * 管理端 Web 层配置：把管理端拦截器挂到 /admin/**，并放开管理端前端的跨域。
 *
 * <p>与用户端的 WebConfig 各管一段前缀，互不影响：
 * 用户端是 /api/v1/**，管理端是 /admin/**。这样“小程序令牌打管理端”和
 * “管理端令牌打小程序”两条越权路径都被物理隔开。
 */
@Configuration
public class AdminWebConfig implements WebMvcConfigurer {

    private final AdminAuthInterceptor adminAuthInterceptor;

    public AdminWebConfig(AdminAuthInterceptor adminAuthInterceptor) {
        this.adminAuthInterceptor = adminAuthInterceptor;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(adminAuthInterceptor)
                .addPathPatterns("/admin/**")
                // 登录、刷新、MFA 第二步、图形验证码是 /admin/** 下的免认证接口
                .excludePathPatterns("/admin/auth/login", "/admin/auth/refresh",
                        "/admin/auth/mfa/verify", "/admin/auth/captcha");
    }

    /**
     * 管理端前端在开发期跑在 Vite dev server（默认 5173）上，与后端不同源；
     * 用 Bearer 头而非 Cookie，因此不需要 allowCredentials。
     */
    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/admin/**")
                .allowedOriginPatterns("http://localhost:*", "http://127.0.0.1:*")
                .allowedMethods("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS")
                .allowedHeaders("*")
                .exposedHeaders("X-Request-Id")
                .maxAge(3600);
    }
}