package com.offerdesk.user.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.offerdesk.user.config.AiProperties;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

/**
 * OpenAI 兼容的 Chat Completions 客户端。
 *
 * <p>只负责一次对话调用和 JSON 提取，不参与任何评分；
 * 未配置、超时、HTTP 错误或输出不是 JSON 时统一抛 {@link AiUnavailableException}，
 * 由调用方决定回退规则引擎还是提示用户。</p>
 */
@Service
public class AiClient {

    private static final Logger log = LoggerFactory.getLogger(AiClient.class);

    private final AiProperties properties;
    private final ObjectMapper objectMapper;
    private final RestClient restClient;

    public AiClient(AiProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(properties.getTimeoutMs());
        factory.setReadTimeout(properties.getTimeoutMs());
        this.restClient = RestClient.builder()
                .baseUrl(trimTrailingSlash(properties.getBaseUrl()))
                .requestFactory(factory)
                .build();
    }

    /** AI 是否具备实际调用条件。 */
    public boolean available() {
        return properties.isEnabled()
                && !isBlank(properties.getApiKey())
                && !isBlank(properties.getBaseUrl())
                && !isBlank(properties.getModel());
    }

    /** 当前使用的模型名，用于报告与文档留痕。 */
    public String model() {
        return properties.getModel();
    }

    /** 当前配置的单次输出上限。 */
    public int maxTokens() {
        return properties.getMaxTokens();
    }

    /**
     * 发起一次 JSON 对话。systemPrompt 约束输出格式，userPrompt 放业务数据。
     * 返回值是模型原始文本，调用方需要用 {@link #readJson(String)} 提取 JSON。
     */
    public String complete(String systemPrompt, String userPrompt, int maxTokens) {
        if (!available()) {
            throw new AiUnavailableException("AI 未启用或缺少 api-key 配置");
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", properties.getModel());
        body.put("messages", List.of(
                Map.of("role", "system", "content", systemPrompt),
                Map.of("role", "user", "content", userPrompt)));
        body.put("temperature", properties.getTemperature());
        body.put("max_tokens", maxTokens);
        try {
            String raw = restClient.post()
                    .uri("/chat/completions")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + properties.getApiKey())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(String.class);
            JsonNode root = objectMapper.readTree(raw);
            JsonNode content = root.path("choices").path(0).path("message").path("content");
            if (content.isMissingNode() || content.asText().isBlank()) {
                throw new AiUnavailableException("模型返回内容为空");
            }
            log.info("ai call ok, model={}, tokens_in={}, tokens_out={}",
                    properties.getModel(),
                    root.path("usage").path("prompt_tokens").asInt(0),
                    root.path("usage").path("completion_tokens").asInt(0));
            return content.asText();
        } catch (AiUnavailableException ex) {
            throw ex;
        } catch (Exception ex) {
            log.warn("ai call failed, model={}", properties.getModel(), ex);
            throw new AiUnavailableException("模型调用失败：" + ex.getMessage());
        }
    }

    /** 从模型输出中提取第一个 JSON 对象，兼容 ```json 包裹和前后说明文字。 */
    public JsonNode readJson(String content) {
        String text = content == null ? "" : content.trim();
        int start = text.indexOf('{');
        int end = text.lastIndexOf('}');
        if (start < 0 || end <= start) {
            throw new AiUnavailableException("模型输出不是有效 JSON");
        }
        try {
            return objectMapper.readTree(text.substring(start, end + 1));
        } catch (Exception ex) {
            throw new AiUnavailableException("模型输出 JSON 解析失败");
        }
    }

    private String trimTrailingSlash(String url) {
        if (url == null) {
            return "";
        }
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
