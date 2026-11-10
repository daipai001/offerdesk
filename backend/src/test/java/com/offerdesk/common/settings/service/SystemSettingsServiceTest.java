package com.offerdesk.common.settings.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.offerdesk.common.security.SettingsSecretCipher;
import com.offerdesk.common.ai.config.AiProperties;
import com.offerdesk.common.settings.mapper.SystemSettingsMapper;
import java.math.BigDecimal;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.Test;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.Mock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

/**
 * 系统开关的运行时读取：缺省一律按开启处理，JSON 损坏也不能静默改变业务行为。
 */
@ExtendWith(MockitoExtension.class)
class SystemSettingsServiceTest {

    @Mock
    private SystemSettingsMapper systemSettingsMapper;

    private SystemSettingsService service() {
        AiProperties aiProperties = new AiProperties();
        aiProperties.setEnabled(true);
        aiProperties.setTimeoutMs(20000);
        aiProperties.setModel("env-model");
        aiProperties.setBaseUrl("https://env.example/v1");
        aiProperties.setApiKey("env-key");
        return new SystemSettingsService(systemSettingsMapper, new ObjectMapper(), aiProperties,
                new SettingsSecretCipher("test-admin-secret"));
    }

    @Test
    void missingSettingsEnableEverything() {
        when(systemSettingsMapper.findValue("feature.flags")).thenReturn(null);
        SystemSettingsService service = service();
        assertTrue(service.externalParseEnabled());
        assertTrue(service.purgeJobEnabled());
        assertTrue(service.wechatPushEnabled());
        assertTrue(service.autoRetryEnabled());
        assertTrue(service.manualReviewEnabled());
    }

    @Test
    void flagsTurnSpecificSwitchesOff() {
        when(systemSettingsMapper.findValue("feature.flags"))
                .thenReturn("{\"wechatPush\":false,\"autoRetry\":false,\"manualReview\":false}");
        SystemSettingsService service = service();
        assertFalse(service.wechatPushEnabled());
        assertFalse(service.autoRetryEnabled());
        assertFalse(service.manualReviewEnabled());
        // 未声明的开关仍按开启处理
        assertTrue(service.externalParseEnabled());
    }

    @Test
    void brokenJsonFallsBackToEnabled() {
        when(systemSettingsMapper.findValue("feature.flags")).thenReturn("{not-json");
        SystemSettingsService service = service();
        assertTrue(service.wechatPushEnabled());
        assertTrue(service.autoRetryEnabled());
        assertTrue(service.manualReviewEnabled());
    }

    @Test
    void retentionDaysUseDefaultsAndConfiguredValues() {
        when(systemSettingsMapper.findValue("retention.policy"))
                .thenReturn("{\"auditDays\":90,\"analyzerDays\":7,\"backupDays\":30}");
        SystemSettingsService service = service();
        assertEquals(90, service.auditRetentionDays());
        assertEquals(7, service.analyzerRetentionDays());
    }

    @Test
    void retentionDaysFallBackWhenMissingOrOutOfRange() {
        when(systemSettingsMapper.findValue("retention.policy"))
                .thenReturn("{\"auditDays\":0,\"analyzerDays\":5000}");
        SystemSettingsService service = service();
        // 越界值按默认处理：不能因为一条脏配置删掉全部历史或永不清理
        assertEquals(730, service.auditRetentionDays());
        assertEquals(30, service.analyzerRetentionDays());
    }

    @Test
    void retentionDaysFallBackWhenJsonBroken() {
        when(systemSettingsMapper.findValue("retention.policy")).thenReturn("{broken");
        SystemSettingsService service = service();
        assertEquals(730, service.auditRetentionDays());
        assertEquals(30, service.analyzerRetentionDays());
    }

    @Test
    void modelRuntimeUsesEnvironmentDefaultsWhenSettingsMissing() {
        when(systemSettingsMapper.findValue("model.config")).thenReturn(null);
        SystemSettingsService.ModelRuntime runtime = service().modelRuntime();
        // 没有保存过设置时，超时回落到部署环境的 AI_TIMEOUT_MS，模型三件套回落到环境变量
        assertEquals(20, runtime.timeoutSeconds());
        assertEquals("RULE", runtime.fallback());
        assertEquals(0, runtime.dailyBudgetCny().compareTo(new BigDecimal("200")));
        assertEquals("env-model", runtime.model());
        assertEquals("https://env.example/v1", runtime.baseUrl());
        assertEquals("env-key", runtime.apiKey());
        assertEquals("ENVIRONMENT", runtime.apiKeySource());
        assertTrue(runtime.enabled());
        assertTrue(runtime.callable());
    }

    @Test
    void modelRuntimeReadsConfiguredValues() {
        SettingsSecretCipher cipher = new SettingsSecretCipher("test-admin-secret");
        String encryptedKey = cipher.encrypt("db-key");
        when(systemSettingsMapper.findValue("model.config"))
                .thenReturn("{\"enabled\":true,\"modelName\":\"db-model\",\"baseUrl\":\"https://db.example/v1\","
                        + "\"apiKey\":\"" + encryptedKey + "\",\"timeoutSeconds\":45,\"fallback\":\"RETRY\","
                        + "\"dailyBudgetCny\":123.5}");
        SystemSettingsService.ModelRuntime runtime = service().modelRuntime();
        assertEquals(45, runtime.timeoutSeconds());
        assertEquals("RETRY", runtime.fallback());
        assertEquals(0, runtime.dailyBudgetCny().compareTo(new BigDecimal("123.5")));
        assertEquals("db-model", runtime.model());
        assertEquals("https://db.example/v1", runtime.baseUrl());
        assertEquals("db-key", runtime.apiKey());
        assertEquals("DATABASE", runtime.apiKeySource());
        assertTrue(runtime.enabled());
        assertTrue(runtime.callable());
    }

    @Test
    void modelRuntimeFallsBackWhenConfiguredValuesInvalid() {
        when(systemSettingsMapper.findValue("model.config"))
                .thenReturn("{\"timeoutSeconds\":0,\"fallback\":\"NOPE\",\"dailyBudgetCny\":-1}");
        SystemSettingsService.ModelRuntime runtime = service().modelRuntime();
        // 越界/非法值不能影响真实调用
        assertEquals(20, runtime.timeoutSeconds());
        assertEquals("RULE", runtime.fallback());
        assertEquals(0, runtime.dailyBudgetCny().compareTo(new BigDecimal("200")));
        assertEquals("env-model", runtime.model());
        assertEquals("ENVIRONMENT", runtime.apiKeySource());
    }

    @Test
    void modelRuntimeFallsBackWhenJsonBroken() {
        when(systemSettingsMapper.findValue("model.config")).thenReturn("{broken");
        SystemSettingsService.ModelRuntime runtime = service().modelRuntime();
        assertEquals(20, runtime.timeoutSeconds());
        assertEquals("RULE", runtime.fallback());
        assertEquals(0, runtime.dailyBudgetCny().compareTo(new BigDecimal("200")));
        assertEquals("env-model", runtime.model());
        assertEquals("ENVIRONMENT", runtime.apiKeySource());
    }

    @Test
    void modelRuntimeIsNotCallableWithoutAnyKey() {
        AiProperties aiProperties = new AiProperties();
        aiProperties.setEnabled(true);
        aiProperties.setTimeoutMs(20000);
        aiProperties.setModel("env-model");
        aiProperties.setBaseUrl("https://env.example/v1");
        aiProperties.setApiKey("");
        when(systemSettingsMapper.findValue("model.config")).thenReturn(null);
        SystemSettingsService service = new SystemSettingsService(systemSettingsMapper,
                new ObjectMapper(), aiProperties, new SettingsSecretCipher("test-admin-secret"));
        SystemSettingsService.ModelRuntime runtime = service.modelRuntime();
        assertFalse(runtime.callable());
        assertEquals("NONE", runtime.apiKeySource());
    }

    @Test
    void modelRuntimeHonorsDatabaseEnabledToggle() {
        when(systemSettingsMapper.findValue("model.config")).thenReturn("{\"enabled\":false}");
        SystemSettingsService.ModelRuntime runtime = service().modelRuntime();
        assertFalse(runtime.enabled());
        assertFalse(runtime.callable());
    }

    @Test
    void modelRuntimeFallsBackToEnvironmentWhenStoredKeyCannotDecrypt() {
        when(systemSettingsMapper.findValue("model.config"))
                .thenReturn("{\"apiKey\":\"enc:v1:broken\"}");
        SystemSettingsService.ModelRuntime runtime = service().modelRuntime();
        assertEquals("env-key", runtime.apiKey());
        assertEquals("ENVIRONMENT", runtime.apiKeySource());
    }
}
