package com.offerdesk.user.support.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.offerdesk.common.web.RequestContext;
import com.offerdesk.user.config.AiProperties;
import java.util.Base64;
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
 * OpenAI 兼容的视觉模型客户端，只用于截图 OCR。
 *
 * <p>DeepSeek 文本模型不支持图片，因此视觉模型使用独立配置：
 * vision-model 为空或 vision-enabled=false 时 OCR 不可用。输出只做文字提取，不参与评分。</p>
 */
@Service
public class AiVisionClient {

    private static final Logger log = LoggerFactory.getLogger(AiVisionClient.class);
    private static final String SYSTEM_PROMPT = """
            你是招聘 JD 截图 OCR 工具。逐字提取图片中的招聘信息，只输出纯文本。
            保留标题、段落和编号；不要总结、不要补全、不要解释、不要输出 markdown。
            """;

    private final AiProperties properties;
    private final ObjectMapper objectMapper;
    private final RestClient restClient;
    private final String model;
    private final String apiKey;
    private final boolean openCode;

    public AiVisionClient(AiProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.model = properties.getVisionModel();
        this.apiKey = firstNonBlank(properties.getVisionApiKey(), properties.getApiKey());
        String baseUrl = trimTrailingSlash(firstNonBlank(properties.getVisionBaseUrl(),
                properties.getBaseUrl()));
        this.openCode = baseUrl.contains("opencode.ai");
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(properties.getVisionTimeoutMs());
        factory.setReadTimeout(properties.getVisionTimeoutMs());
        this.restClient = RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(factory)
                .build();
    }

    /** 视觉 OCR 是否可用：必须显式启用并配置模型，接口地址/密钥可回退文本模型。 */
    public boolean available() {
        if (!properties.isVisionEnabled() || isBlank(model) || isBlank(apiKey)) {
            return false;
        }
        return !isBlank(properties.getVisionBaseUrl()) || !isBlank(properties.getBaseUrl());
    }

    public String model() {
        return model;
    }

    /**
     * 把图片以 data URL 传给视觉模型，返回提取到的纯文本。
     */
    public VisionResult extractText(byte[] image, String mimeType) {
        if (!available()) {
            throw new AiUnavailableException("视觉 OCR 未配置");
        }
        long startedAt = System.nanoTime();
        String dataUrl = "data:" + mimeType + ";base64,"
                + Base64.getEncoder().encodeToString(image);
        Map<String, Object> imageUrl = Map.of("url", dataUrl);
        Map<String, Object> userContent = new LinkedHashMap<>();
        userContent.put("type", "text");
        userContent.put("text", "请提取这张招聘截图中的全部文字。");
        Map<String, Object> imagePart = new LinkedHashMap<>();
        imagePart.put("type", "image_url");
        imagePart.put("image_url", imageUrl);
        List<Map<String, Object>> content = List.of(userContent, imagePart);

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", model);
        body.put("messages", List.of(
                Map.of("role", "system", "content", SYSTEM_PROMPT),
                Map.of("role", "user", "content", content)));
        body.put("temperature", 0.0);
        body.put("max_tokens", Math.max(properties.getMaxTokens(), 2000));
        try {
            RestClient.RequestBodySpec request = restClient.post()
                    .uri("/chat/completions")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + apiKey)
                    .header(HttpHeaders.USER_AGENT, "OfferDesk/1.0 (vision-ocr)")
                    .contentType(MediaType.APPLICATION_JSON);
            if (openCode) {
                // OpenCode Go 要求客户端发送稳定的会话 ID，用于路由与提示词缓存。
                request = request.header("x-opencode-session", sessionId());
            }
            String raw = request.body(body).retrieve().body(String.class);
            JsonNode root = objectMapper.readTree(raw);
            JsonNode text = root.path("choices").path(0).path("message").path("content");
            if (text.isMissingNode() || text.asText().isBlank()) {
                throw new AiUnavailableException("视觉模型返回内容为空");
            }
            int tokensIn = root.path("usage").path("prompt_tokens").asInt(0);
            int tokensOut = root.path("usage").path("completion_tokens").asInt(0);
            long latencyMs = Math.max(0, (System.nanoTime() - startedAt) / 1_000_000);
            log.info("ai vision ocr ok, model={}, tokens_in={}, tokens_out={}", model, tokensIn, tokensOut);
            return new VisionResult(text.asText(), tokensIn, tokensOut, latencyMs);
        } catch (AiUnavailableException ex) {
            throw ex;
        } catch (Exception ex) {
            log.warn("ai vision ocr failed, model={}", model, ex);
            throw new AiUnavailableException("视觉 OCR 调用失败：" + ex.getMessage());
        }
    }

    private String firstNonBlank(String first, String second) {
        if (first != null && !first.isBlank()) {
            return first;
        }
        return second == null ? "" : second;
    }

    /**
     * OpenCode Go / Zen 的路由会话 ID：同一用户保持稳定，便于提示词缓存与路由。
     */
    private String sessionId() {
        Long userId = RequestContext.currentUserId();
        return "offerdesk-vision-" + (userId == null ? "anonymous" : userId);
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

    public record VisionResult(String text, int tokensIn, int tokensOut, long latencyMs) {
    }
}
