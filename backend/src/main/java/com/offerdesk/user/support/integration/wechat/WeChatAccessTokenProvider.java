package com.offerdesk.user.support.integration.wechat;

import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * 微信 access_token 提供者：进程内不缓存，统一放 Redis，避免多实例各自刷新互相顶掉。
 */
@Service
public class WeChatAccessTokenProvider {

    private static final String TOKEN_KEY = "wechat:access-token";
    private static final String TOKEN_URL = "https://api.weixin.qq.com/cgi-bin/token";

    private final StringRedisTemplate redis;
    private final RestClient restClient;
    private final String appId;
    private final String appSecret;

    public WeChatAccessTokenProvider(StringRedisTemplate redis,
            @Value("${offerdesk.wechat.app-id:}") String appId,
            @Value("${offerdesk.wechat.app-secret:}") String appSecret) {
        this.redis = redis;
        this.appId = appId;
        this.appSecret = appSecret;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(5_000);
        factory.setReadTimeout(10_000);
        this.restClient = RestClient.builder().requestFactory(factory).build();
    }

    public String getToken() {
        String cached = redis.opsForValue().get(TOKEN_KEY);
        if (cached != null && !cached.isBlank()) {
            return cached;
        }
        if (appId.isBlank() || appSecret.isBlank()) {
            throw new IllegalStateException("微信 app-id / app-secret 未配置，无法获取 access_token");
        }

        TokenResponse response = restClient.get()
                .uri(UriComponentsBuilder.fromUriString(TOKEN_URL)
                        .queryParam("grant_type", "client_credential")
                        .queryParam("appid", appId)
                        .queryParam("secret", appSecret)
                        .build(true).toUri())
                .retrieve()
                .body(TokenResponse.class);
        if (response == null || response.accessToken == null || response.accessToken.isBlank()) {
            String reason = response == null ? "empty response"
                    : response.errcode + " " + (response.errmsg == null ? "" : response.errmsg);
            throw new IllegalStateException("获取微信 access_token 失败: " + reason);
        }

        int expiresIn = response.expiresIn == null ? 7200 : response.expiresIn;
        // 提前 5 分钟过期，避免临界时间点发送失败。
        long ttl = Math.max(60, expiresIn - 300);
        redis.opsForValue().set(TOKEN_KEY, response.accessToken, Duration.ofSeconds(ttl));
        return response.accessToken;
    }

    /** token 失效时清掉缓存，下次重新获取。 */
    public void invalidate() {
        redis.delete(TOKEN_KEY);
    }

    record TokenResponse(String accessToken, Integer expiresIn, Integer errcode, String errmsg) {
    }
}
