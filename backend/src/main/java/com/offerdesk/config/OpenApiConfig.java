package com.offerdesk.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springdoc.core.models.GroupedOpenApi;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Swagger/OpenAPI 配置。
 *
 * <p>用户端与管理端是两份独立契约，用 springdoc 的 group 拆开：
 * <ul>
 *   <li>{@code /v3/api-docs/user} —— 小程序接口，对应《OfferDesk-接口文档》；</li>
 *   <li>{@code /v3/api-docs/admin} —— 管理端接口，对应管理端 OpenAPI。</li>
 * </ul>
 * 两个 group 共用同一个 {@code bearerAuth} 方案名，但实际签发密钥与令牌类型不同，
 * 因此「用户端契约里的令牌」在管理端一律无效。
 */
@Configuration
public class OpenApiConfig {

    /** 用户端契约版本，与《OfferDesk-接口文档》封面一致。 */
    private static final String USER_API_VERSION = "1.9.6";
    /** 管理端契约版本，与管理端 OpenAPI 一致。 */
    private static final String ADMIN_API_VERSION = "1.9.5";

    @Bean
    public GroupedOpenApi userApi() {
        return GroupedOpenApi.builder()
                .group("user")
                .pathsToMatch("/api/v1/**")
                .addOpenApiCustomizer(openApi -> openApi.setInfo(new Info()
                        .title("OfferDesk 用户端 API")
                        .version(USER_API_VERSION)
                        .description("求职投递作战台接口；登录接口公开，其余业务接口需要 Bearer Token。"
                                + "小程序令牌不能访问 /admin/**。")))
                .build();
    }

    @Bean
    public GroupedOpenApi adminApi() {
        return GroupedOpenApi.builder()
                .group("admin")
                .pathsToMatch("/admin/**")
                .addOpenApiCustomizer(openApi -> openApi.setInfo(new Info()
                        .title("OfferDesk 管理端 API")
                        .version(ADMIN_API_VERSION)
                        .description("运营管理后台接口；仅 /admin/auth/captcha、/admin/auth/login、"
                                + "/admin/auth/refresh 与 /admin/auth/mfa/verify 公开"
                                + "（分别凭验证码 / 口令 / refresh / mfa_ticket），"
                                + "其余接口需要管理端 Bearer Token；用户端令牌一律拒绝。")))
                .build();
    }

    /** 两个契约共用的安全方案声明；声明相同，实际校验各自独立。 */
    @Bean
    public OpenAPI offerDeskOpenAPI() {
        return new OpenAPI()
                .components(new Components()
                        .addSecuritySchemes("bearerAuth", new SecurityScheme()
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")));
    }
}