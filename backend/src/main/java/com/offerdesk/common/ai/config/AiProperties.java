package com.offerdesk.common.ai.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * AI 能力配置。默认关闭，启用后通过 OpenAI 兼容的 Chat Completions 协议调用。
 * 密钥只从环境变量注入，不写入代码库；未配置时所有 AI 能力自动降级为规则引擎。
 */
@Component
@ConfigurationProperties(prefix = "offerdesk.ai")
public class AiProperties {

    /** 是否启用 AI 抽取与 AI 分析。 */
    private boolean enabled = false;
    /** OpenAI 兼容接口地址，例如 https://api.deepseek.com/v1。 */
    private String baseUrl = "https://api.deepseek.com/v1";
    /** 接口密钥，必须通过环境变量 AI_API_KEY 注入。 */
    private String apiKey = "";
    /** 模型名，例如 deepseek-chat。 */
    private String model = "deepseek-chat";
    /** 连接与读取超时，单位毫秒。 */
    private int timeoutMs = 20000;
    /** 单次输出上限，避免模型返回过长文本。 */
    private int maxTokens = 1600;
    /** 采样温度；抽取与分析都用低温，减少随机性。 */
    private double temperature = 0.2;
    /** 输入 token 单价（元/百万 token），用于成本估算与预算拦截。 */
    private String inputPricePerMillionCny = "2.0";
    /** 输出 token 单价（元/百万 token），用于成本估算与预算拦截。 */
    private String outputPricePerMillionCny = "8.0";
    /** 是否启用截图 OCR；需要单独的视觉模型，DeepSeek 文本模型不支持图片。 */
    private boolean visionEnabled = false;
    /** 视觉模型接口地址；为空时回退 base-url。 */
    private String visionBaseUrl = "";
    /** 视觉模型密钥；为空时回退 api-key。 */
    private String visionApiKey = "";
    /** 视觉模型名，例如 gpt-4o-mini 或 qwen-vl-plus。 */
    private String visionModel = "";
    /** 视觉模型超时，图片上传和识别通常更慢。 */
    private int visionTimeoutMs = 30000;

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getBaseUrl() {
        return baseUrl;
    }

    public void setBaseUrl(String baseUrl) {
        this.baseUrl = baseUrl;
    }

    public String getApiKey() {
        return apiKey;
    }

    public void setApiKey(String apiKey) {
        this.apiKey = apiKey;
    }

    public String getModel() {
        return model;
    }

    public void setModel(String model) {
        this.model = model;
    }

    public int getTimeoutMs() {
        return timeoutMs;
    }

    public void setTimeoutMs(int timeoutMs) {
        this.timeoutMs = timeoutMs;
    }

    public int getMaxTokens() {
        return maxTokens;
    }

    public void setMaxTokens(int maxTokens) {
        this.maxTokens = maxTokens;
    }

    public double getTemperature() {
        return temperature;
    }

    public void setTemperature(double temperature) {
        this.temperature = temperature;
    }

    public java.math.BigDecimal getInputPricePerMillionCny() {
        return new java.math.BigDecimal(inputPricePerMillionCny);
    }

    public void setInputPricePerMillionCny(String inputPricePerMillionCny) {
        this.inputPricePerMillionCny = inputPricePerMillionCny;
    }

    public java.math.BigDecimal getOutputPricePerMillionCny() {
        return new java.math.BigDecimal(outputPricePerMillionCny);
    }

    public void setOutputPricePerMillionCny(String outputPricePerMillionCny) {
        this.outputPricePerMillionCny = outputPricePerMillionCny;
    }

    public boolean isVisionEnabled() {
        return visionEnabled;
    }

    public void setVisionEnabled(boolean visionEnabled) {
        this.visionEnabled = visionEnabled;
    }

    public String getVisionBaseUrl() {
        return visionBaseUrl;
    }

    public void setVisionBaseUrl(String visionBaseUrl) {
        this.visionBaseUrl = visionBaseUrl;
    }

    public String getVisionApiKey() {
        return visionApiKey;
    }

    public void setVisionApiKey(String visionApiKey) {
        this.visionApiKey = visionApiKey;
    }

    public String getVisionModel() {
        return visionModel;
    }

    public void setVisionModel(String visionModel) {
        this.visionModel = visionModel;
    }

    public int getVisionTimeoutMs() {
        return visionTimeoutMs;
    }

    public void setVisionTimeoutMs(int visionTimeoutMs) {
        this.visionTimeoutMs = visionTimeoutMs;
    }
}
