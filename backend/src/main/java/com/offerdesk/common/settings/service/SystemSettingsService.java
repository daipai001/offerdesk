package com.offerdesk.common.settings.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.offerdesk.common.security.SettingsSecretCipher;
import com.offerdesk.common.ai.AiClient;
import com.offerdesk.common.ai.config.AiProperties;
import com.offerdesk.common.settings.mapper.SystemSettingsMapper;
import java.math.BigDecimal;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * 系统设置的运行时读取：只暴露会影响业务行为的开关。
 *
 * <p>管理端写 system_settings，这里负责让开关真正生效：
 * <ul>
 *   <li>externalParse=false：所有解析强制走规则引擎；</li>
 *   <li>purgeJob=false：暂停注销清理调度；</li>
 *   <li>wechatPush=false：停止发送微信订阅消息（站内待办照常生成）；</li>
 *   <li>autoRetry=false：解析失败不再自动重试，只保留管理端手动重试；</li>
 *   <li>manualReview=false：新匹配报告自动放行，不进入待复核队列。</li>
 * </ul>
 * 另外对外提供保留策略的读取：审计日志与解析日志的保留天数由清理任务消费。
 * 读取失败或 JSON 损坏按默认开启处理并告警 —— 不静默改变业务行为。
 */
@Service
public class SystemSettingsService {

    private static final Logger log = LoggerFactory.getLogger(SystemSettingsService.class);
    private static final String FEATURE_FLAGS_KEY = "feature.flags";
    private static final String RETENTION_POLICY_KEY = "retention.policy";
    private static final String MODEL_CONFIG_KEY = "model.config";
    private static final int DEFAULT_AUDIT_DAYS = 730;
    private static final int DEFAULT_ANALYZER_DAYS = 30;
    private static final int MIN_RETENTION_DAYS = 1;
    private static final int MAX_RETENTION_DAYS = 3650;
    private static final int MIN_MODEL_TIMEOUT_SECONDS = 1;
    private static final int MAX_MODEL_TIMEOUT_SECONDS = 600;
    private static final BigDecimal DEFAULT_DAILY_BUDGET = new BigDecimal("200");
    private static final BigDecimal MAX_DAILY_BUDGET = BigDecimal.valueOf(1_000_000L);

    private final SystemSettingsMapper systemSettingsMapper;
    private final ObjectMapper objectMapper;
    private final AiProperties aiProperties;
    private final SettingsSecretCipher settingsSecretCipher;

    public SystemSettingsService(SystemSettingsMapper systemSettingsMapper, ObjectMapper objectMapper,
            AiProperties aiProperties, SettingsSecretCipher settingsSecretCipher) {
        this.systemSettingsMapper = systemSettingsMapper;
        this.objectMapper = objectMapper;
        this.aiProperties = aiProperties;
        this.settingsSecretCipher = settingsSecretCipher;
    }

    /** 全局外部解析开关；关闭后解析一律走规则引擎。 */
    public boolean externalParseEnabled() {
        return flag("externalParse");
    }

    /** 注销清理调度开关；关闭后定时任务跳过执行。 */
    public boolean purgeJobEnabled() {
        return flag("purgeJob");
    }

    /** 微信订阅消息推送开关；关闭后调度跳过发送，站内待办不受影响。 */
    public boolean wechatPushEnabled() {
        return flag("wechatPush");
    }

    /** 解析失败自动重试开关；关闭后只保留管理端手动重试。 */
    public boolean autoRetryEnabled() {
        return flag("autoRetry");
    }

    /** 匹配报告人工复核开关；关闭后新报告直接标记 REVIEWED，不再进入待复核队列。 */
    public boolean manualReviewEnabled() {
        return flag("manualReview");
    }

    /** 审计日志保留天数；缺省与设置页默认值一致（730 天）。 */
    public int auditRetentionDays() {
        return retentionDays("auditDays", DEFAULT_AUDIT_DAYS);
    }

    /** 解析日志保留天数；缺省与设置页默认值一致（30 天）。 */
    public int analyzerRetentionDays() {
        return retentionDays("analyzerDays", DEFAULT_ANALYZER_DAYS);
    }

    /** 数据库备份保留天数；由备份清理任务消费。 */
    public int backupRetentionDays() {
        return retentionDays("backupDays", 30);
    }

    /**
     * 模型运行的生效配置。
     *
     * <p>超时与降级策略会被 {@code AiClient} 直接消费；每日预算只用于运营总览告警，
     * 不阻断模型调用。缺省值来自部署环境（AI_TIMEOUT_MS）与内置默认。</p>
     */
    public ModelRuntime modelRuntime() {
        Map<String, Object> config = modelConfig();
        boolean enabled = aiProperties.isEnabled();
        Object enabledValue = config.get("enabled");
        if (enabledValue instanceof Boolean flag) {
            enabled = flag;
        }
        int timeoutSeconds = defaultModelTimeoutSeconds();
        Object timeout = config.get("timeoutSeconds");
        if (timeout instanceof Number number) {
            int value = number.intValue();
            if (value >= MIN_MODEL_TIMEOUT_SECONDS && value <= MAX_MODEL_TIMEOUT_SECONDS) {
                timeoutSeconds = value;
            }
        }
        String fallback = "RULE";
        Object fallbackValue = config.get("fallback");
        if (fallbackValue instanceof String text && ("RULE".equals(text) || "RETRY".equals(text))) {
            fallback = text;
        }
        BigDecimal dailyBudget = DEFAULT_DAILY_BUDGET;
        Object budget = config.get("dailyBudgetCny");
        if (budget instanceof Number number) {
            BigDecimal value = new BigDecimal(number.toString());
            if (value.signum() >= 0 && value.compareTo(MAX_DAILY_BUDGET) <= 0) {
                dailyBudget = value;
            }
        }
        String storedModel = storedText(config.get("modelName"));
        String model = storedModel != null ? storedModel : nullToEmpty(aiProperties.getModel());
        String storedBaseUrl = storedText(config.get("baseUrl"));
        String baseUrl = storedBaseUrl != null ? storedBaseUrl : nullToEmpty(aiProperties.getBaseUrl());
        String storedApiKey = storedText(config.get("apiKey"));
        String databaseApiKey = storedApiKey == null ? null : settingsSecretCipher.decrypt(storedApiKey);
        if (storedApiKey != null && (databaseApiKey == null || databaseApiKey.isBlank())) {
            log.warn("model api key decrypt failed, fallback to environment");
            databaseApiKey = null;
        }
        String apiKey = databaseApiKey != null ? databaseApiKey : nullToEmpty(aiProperties.getApiKey());
        String apiKeySource = databaseApiKey != null ? "DATABASE"
                : (!apiKey.isBlank() ? "ENVIRONMENT" : "NONE");
        return new ModelRuntime(enabled, timeoutSeconds, fallback, dailyBudget, model, baseUrl, apiKey,
                apiKeySource);
    }

    public int modelTimeoutSeconds() {
        return modelRuntime().timeoutSeconds();
    }

    public String modelFallback() {
        return modelRuntime().fallback();
    }

    public BigDecimal modelDailyBudgetCny() {
        return modelRuntime().dailyBudgetCny();
    }

    private int defaultModelTimeoutSeconds() {
        int fromProperties = (int) Math.ceil(aiProperties.getTimeoutMs() / 1000.0);
        return Math.max(MIN_MODEL_TIMEOUT_SECONDS, fromProperties);
    }

    private static String storedText(Object value) {
        if (value instanceof String text && !text.isBlank()) {
            return text.trim();
        }
        return null;
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private Map<String, Object> modelConfig() {
        String json = systemSettingsMapper.findValue(MODEL_CONFIG_KEY);
        if (json == null || json.isBlank()) {
            return Map.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<Map<String, Object>>() {
            });
        } catch (JsonProcessingException ex) {
            log.warn("read model config failed: {}", ex.getMessage());
            return Map.of();
        }
    }

    /** 模型配置的运行时快照：超时、降级与预算保证在合法范围内；模型三件套按数据库覆盖 / 环境变量解析。 */
    public record ModelRuntime(
            boolean enabled,
            int timeoutSeconds,
            String fallback,
            BigDecimal dailyBudgetCny,
            String model,
            String baseUrl,
            String apiKey,
            String apiKeySource) {

        /** 是否具备发起模型调用的最低配置。 */
        public boolean callable() {
            return enabled && !model.isBlank() && !baseUrl.isBlank() && !apiKey.isBlank();
        }

        public boolean apiKeyConfigured() {
            return !apiKey.isBlank();
        }
    }

    private int retentionDays(String name, int fallback) {
        String json = systemSettingsMapper.findValue(RETENTION_POLICY_KEY);
        if (json == null || json.isBlank()) {
            return fallback;
        }
        try {
            Map<String, Object> policy = objectMapper.readValue(json,
                    new TypeReference<Map<String, Object>>() {
                    });
            Object value = policy.get(name);
            if (!(value instanceof Number number)) {
                return fallback;
            }
            int days = number.intValue();
            // 越界值按默认处理：清理任务不因为一条脏配置删掉全部历史
            return days >= MIN_RETENTION_DAYS && days <= MAX_RETENTION_DAYS ? days : fallback;
        } catch (JsonProcessingException ex) {
            log.warn("read retention policy failed: {}", ex.getMessage());
            return fallback;
        }
    }

    private boolean flag(String name) {
        String json = systemSettingsMapper.findValue(FEATURE_FLAGS_KEY);
        if (json == null || json.isBlank()) {
            return true;
        }
        try {
            Map<String, Object> flags = objectMapper.readValue(json, new TypeReference<Map<String, Object>>() {
            });
            Object value = flags.get(name);
            return !(value instanceof Boolean flag) || flag;
        } catch (JsonProcessingException ex) {
            log.warn("read feature flags failed: {}", ex.getMessage());
            return true;
        }
    }
}