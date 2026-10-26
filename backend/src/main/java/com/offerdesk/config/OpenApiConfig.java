package com.offerdesk.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Swagger/OpenAPI 配置。声明 Bearer JWT 安全方案，便于在文档页直接调试接口。
 */
@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI offerDeskOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("OfferDesk API")
                        .version("1.9.0")
                        .description("求职投递作战台接口；登录接口公开，其余业务接口需要 Bearer Token"))
                .components(new Components()
                        .addSecuritySchemes("bearerAuth", new SecurityScheme()
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")));
    }
}
