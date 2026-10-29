package com.offerdesk.user.config;

import com.offerdesk.user.service.AvatarStorage;
import com.offerdesk.user.security.AuthInterceptor;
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

    public WebConfig(AuthInterceptor authInterceptor, AvatarStorage avatarStorage) {
        this.authInterceptor = authInterceptor;
        this.avatarStorage = avatarStorage;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(authInterceptor)
                .addPathPatterns("/api/v1/**")
                .excludePathPatterns("/api/v1/auth/**", "/api/v1/health");
    }

    /**
     * 本地 H5 预览需要跨域；小程序请求不受浏览器 CORS 限制。
     */
    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/api/v1/**")
                .allowedOriginPatterns("http://localhost:*", "http://127.0.0.1:*")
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
