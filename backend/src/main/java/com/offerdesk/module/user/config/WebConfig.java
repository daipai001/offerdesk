package com.offerdesk.module.user.config;

import com.offerdesk.config.CorsProperties;
import com.offerdesk.module.user.storage.support.AvatarStorage;
import com.offerdesk.module.user.auth.security.AuthInterceptor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Web 层统一配置：认证拦截器、本地 H5 跨域、头像静态资源映射。
 */
@Configuration
public class WebConfig implements WebMvcConfigurer {

    private final AuthInterceptor authInterceptor;
    private final AvatarStorage avatarStorage;
    private final CorsProperties corsProperties;

    public WebConfig(AuthInterceptor authInterceptor, AvatarStorage avatarStorage,
            CorsProperties corsProperties) {
        this.authInterceptor = authInterceptor;
        this.avatarStorage = avatarStorage;
        this.corsProperties = corsProperties;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(authInterceptor)
                .addPathPatterns("/api/v1/**")
                .excludePathPatterns("/api/v1/auth/**", "/api/v1/health", "/api/v1/health/**");
    }

    /**
     * H5 预览/管理端需要跨域；小程序请求不受浏览器 CORS 限制。
     * 允许来源由 offerdesk.cors.allowed-origins（CORS_ALLOWED_ORIGINS）配置，
     * 不再把 localhost 写死在代码里。
     */
    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/api/v1/**")
                .allowedOriginPatterns(corsProperties.originPatterns())
                .allowedMethods("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS")
                .allowedHeaders("*")
                .exposedHeaders("X-Request-Id")
                .maxAge(3600);
    }

    /**
     * 头像文件对外只读访问；文件名含随机串，不暴露用户目录结构。
     */
    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        String location = avatarStorage.root().toUri().toString();
        if (!location.endsWith("/")) {
            location += "/";
        }
        registry.addResourceHandler("/media/avatars/**").addResourceLocations(location);
    }
}
