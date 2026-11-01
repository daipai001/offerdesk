package com.offerdesk.config;

import java.util.ArrayList;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 浏览器跨域来源配置。
 *
 * <p>默认只放开本机开发端口；部署时通过 {@code CORS_ALLOWED_ORIGINS}
 * 注入实际前端域名，例如：
 * <pre>
 * CORS_ALLOWED_ORIGINS=https://admin.example.com,https://app.example.com
 * </pre>
 * 支持 Spring 的 origin pattern 通配（如 {@code https://*.example.com}）。
 * 不要在生产环境使用 {@code *}，尤其是后续启用 Cookie 凭证时。
 */
@Component
@ConfigurationProperties(prefix = "offerdesk.cors")
public class CorsProperties {

    private static final List<String> DEFAULT_ORIGINS = List.of(
            "http://localhost",
            "http://localhost:*",
            "http://127.0.0.1",
            "http://127.0.0.1:*");

    /**
     * 逗号分隔的允许来源。Spring 会把 YAML/环境变量中的逗号分隔字符串绑定为 List。
     */
    private List<String> allowedOrigins = new ArrayList<>(DEFAULT_ORIGINS);

    public List<String> getAllowedOrigins() {
        return allowedOrigins;
    }

    public void setAllowedOrigins(List<String> allowedOrigins) {
        this.allowedOrigins = allowedOrigins;
    }

    /**
     * 清理空项并返回 Spring CORS 需要的数组；配置为空时回退到本机开发默认值，
     * 避免误填空值导致整个前端无法联调。
     */
    public String[] originPatterns() {
        if (allowedOrigins == null) {
            return DEFAULT_ORIGINS.toArray(String[]::new);
        }
        String[] cleaned = allowedOrigins.stream()
                .filter(value -> value != null && !value.isBlank())
                .map(String::trim)
                .toArray(String[]::new);
        return cleaned.length == 0 ? DEFAULT_ORIGINS.toArray(String[]::new) : cleaned;
    }
}
