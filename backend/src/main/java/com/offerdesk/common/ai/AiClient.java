package com.offerdesk.common.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.offerdesk.common.ai.config.AiProperties;
import com.offerdesk.common.settings.service.SystemSettingsService;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

/**
 * OpenAI 兼容的 Chat Completions 客户端。
 *
 * <p>只负责一次对话调用和 JSON 提取，不参与任何评分；
 * 未配置、超时、HTTP 错误或输出不是 JSON 时统一抛 {@link AiUnavailableException}，
 * 由调用方决定回退规则引擎还是提示用户。</p>
 *
 * <p>运行参数来自系统设置的 model.config：单次超时直接作用于 HTTP 连接/读取超时，
 * fallback=RETRY 时失败会重试一次再抛错；模型地址与密钥仍只从部署环境读取。</p>
 */
@Service
public class AiClient {

    private static final Logger log = LoggerFactory.getLogger(AiClient.class);

    private final AiProperties properties;
    private final SystemSettingsService systemSettingsService;
    private final ObjectMapper objectMapper;

    public AiClient(AiProperties properties, SystemSettingsService systemSettingsService,
            ObjectMapper objectMapper) {
        this.properties = properties;
        this.systemSettingsService = systemSettingsService;
        this.objectMapper = objectMapper;
    }

    /** AI 是否具备实际调用条件。 */
    public boolean available() {
        return systemSettingsService.modelRuntime().callable();
    }

    /** 当前是否启用 AI（数据库覆盖优先，其次部署环境 AI_ENABLED）。 */
    public boolean enabled() {
        return systemSettingsService.modelRuntime().enabled();
    }

    /** 当前是否配置了接口密钥（数据库覆盖或部署环境，只返回布尔值）。 */
    public boolean apiKeyConfigured() {
        return systemSettingsService.modelRuntime().apiKeyConfigured();
    }

    /** 当前生效的接口地址（数据库覆盖优先，其次部署环境）。 */
    public String baseUrl() {
        return systemSettingsService.modelRuntime().baseUrl();
    }

    /** 当前生效的模型名，用于报告与文档留痕。 */
    public String model() {
        return systemSettingsService.modelRuntime().model();
    }

    /** 当前配置的单次输出上限。 */
    public int maxTokens() {
        return properties.getMaxTokens();
    }

    /**
     * 发起一次 JSON 对话，返回模型原始文本；不关心 token 用量的调用方使用这个重载。
     */
    public String complete(String systemPrompt, String userPrompt, int maxTokens) {
        return completeWithUsage(systemPrompt, userPrompt, maxTokens).content();
    }

    /**
     * 发起一次 JSON 对话，并带回 token 用量。成本与预算由调用方统一落库，
     * 客户端只负责把模型返回的 usage 原样带出来。
     */
    public AiCompletion completeWithUsage(String systemPrompt, String userPrompt, int maxTokens) {
        SystemSettingsService.ModelRuntime runtime = systemSettingsService.modelRuntime();
        if (!runtime.callable()) {
            throw new AiUnavailableException("AI 未启用或缺少模型 / 接口地址 / api-key 配置");
        }
        int timeoutMs = Math.max(1000, runtime.timeoutSeconds() * 1000);
        long startedAt = System.nanoTime();
        try {
            AiCompletion completion = doComplete(systemPrompt, userPrompt, maxTokens, timeoutMs, runtime);
            return withLatency(completion, startedAt);
        } catch (Exception first) {
            if ("RETRY".equals(runtime.fallback())) {
                log.warn("ai call failed, retrying once (fallback=RETRY), model={}",
                        runtime.model(), first);
                try {
                    AiCompletion completion = doComplete(systemPrompt, userPrompt, maxTokens, timeoutMs, runtime);
                    return withLatency(completion, startedAt);
                } catch (Exception second) {
                    log.warn("ai retry failed, model={}", runtime.model(), second);
                    throw new AiUnavailableException("模型调用失败：" + failureMessage(second));
                }
            }
            log.warn("ai call failed, model={}", runtime.model(), first);
            throw new AiUnavailableException("模型调用失败：" + failureMessage(first));
        }
    }

    private AiCompletion withLatency(AiCompletion completion, long startedAt) {
        long latencyMs = Math.max(0, (System.nanoTime() - startedAt) / 1_000_000);
        return new AiCompletion(completion.content(), completion.tokensIn(), completion.tokensOut(), latencyMs);
    }

    private AiCompletion doComplete(String systemPrompt, String userPrompt, int maxTokens, int timeoutMs,
            SystemSettingsService.ModelRuntime runtime) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", runtime.model());
        body.put("messages", List.of(
                Map.of("role", "system", "content", systemPrompt),
                Map.of("role", "user", "content", userPrompt)));
        body.put("temperature", properties.getTemperature());
        body.put("max_tokens", maxTokens);

        String raw = client(timeoutMs, runtime.baseUrl()).post()
                .uri("/chat/completions")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + runtime.apiKey())
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .body(String.class);
        JsonNode root = objectMapper.readTree(raw);
        JsonNode content = root.path("choices").path(0).path("message").path("content");
        if (content.isMissingNode() || content.asText().isBlank()) {
            throw new AiUnavailableException("模型返回内容为空");
        }
        int tokensIn = root.path("usage").path("prompt_tokens").asInt(0);
        int tokensOut = root.path("usage").path("completion_tokens").asInt(0);
        log.info("ai call ok, model={}, tokens_in={}, tokens_out={}",
                runtime.model(), tokensIn, tokensOut);
        return new AiCompletion(content.asText(), tokensIn, tokensOut, 0);
    }

    private RestClient client(int timeoutMs, String baseUrl) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(timeoutMs);
        factory.setReadTimeout(timeoutMs);
        return RestClient.builder()
                .baseUrl(trimTrailingSlash(baseUrl))
                .requestFactory(factory)
                .build();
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

    private String failureMessage(Exception ex) {
        String message = ex.getMessage();
        return message == null || message.isBlank() ? ex.getClass().getSimpleName() : message;
    }

    private String trimTrailingSlash(String url) {
        if (url == null) {
            return "";
        }
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }

    public record AiCompletion(String content, int tokensIn, int tokensOut, long latencyMs) {
    }
}
