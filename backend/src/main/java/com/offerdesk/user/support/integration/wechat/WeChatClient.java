package com.offerdesk.user.support.integration.wechat;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.offerdesk.common.api.BizException;
import com.offerdesk.common.api.ErrorCode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * 微信 code2Session 适配器。正式 AppID/Secret 通过环境变量注入。
 * 注意：微信该接口成功时返回 text/plain，因此先取字符串再自行解析 JSON。
 */
@Component
public class WeChatClient {

    private static final Logger log = LoggerFactory.getLogger(WeChatClient.class);

    private final RestClient client;
    private final ObjectMapper objectMapper;
    private final String appId;
    private final String appSecret;

    public WeChatClient(RestClient.Builder builder, ObjectMapper objectMapper,
            @Value("${offerdesk.wechat.app-id:}") String appId,
            @Value("${offerdesk.wechat.app-secret:}") String appSecret) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(5_000);
        factory.setReadTimeout(10_000);
        this.client = builder.baseUrl("https://api.weixin.qq.com")
                .requestFactory(factory)
                .build();
        this.objectMapper = objectMapper;
        this.appId = appId;
        this.appSecret = appSecret;
    }

    /**
     * 调用微信 jscode2session。微信成功响应是 text/plain，因此先取字符串再解析。
     * openid 为空视为登录失败，返回 401。
     */
    public WechatSession code2Session(String code) {
        if (appId.isBlank() || appSecret.isBlank()) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "微信登录未配置，请配置 WECHAT_APP_ID / WECHAT_APP_SECRET");
        }

        String body;
        try {
            body = client.get()
                    .uri(uri -> uri.path("/sns/jscode2session")
                            .queryParam("appid", appId)
                            .queryParam("secret", appSecret)
                            .queryParam("js_code", code)
                            .queryParam("grant_type", "authorization_code")
                            .build())
                    .retrieve()
                    .body(String.class);
        } catch (RestClientException ex) {
            log.error("wechat code2session request failed", ex);
            throw new BizException(ErrorCode.INTERNAL_ERROR, "微信登录服务暂不可用，请稍后重试");
        }

        WechatSession session;
        try {
            session = objectMapper.readValue(body, WechatSession.class);
        } catch (JsonProcessingException ex) {
            log.error("wechat code2session response parse failed: {}", body, ex);
            throw new BizException(ErrorCode.INTERNAL_ERROR, "微信登录响应解析失败");
        }

        if (session == null || session.openid() == null || session.openid().isBlank()) {
            log.warn("wechat code2session rejected, errcode={}, errmsg={}", session == null ? null : session.errcode(),
                    session == null ? null : session.errmsg());
            throw new BizException(ErrorCode.UNAUTHORIZED, "微信登录失败，请重新授权");
        }
        return session;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record WechatSession(String openid, String unionid,
            @JsonProperty("session_key") String sessionKey,
            Integer errcode, String errmsg) {
    }
}
