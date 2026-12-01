package com.offerdesk.module.admin.assistant.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.offerdesk.common.ai.AiClient;
import com.offerdesk.common.ai.AiUnavailableException;
import com.offerdesk.common.ratelimit.RateLimitService;
import com.offerdesk.common.settings.service.SystemSettingsService;
import com.offerdesk.module.admin.assistant.domain.dto.AssistantChatRequest;
import com.offerdesk.module.admin.assistant.domain.vo.AssistantChatVO;
import com.offerdesk.module.admin.assistant.service.AdminAssistantContextService;
import com.offerdesk.module.admin.assistant.support.AssistantContext;
import com.offerdesk.module.admin.audit.service.AdminAuditService;
import com.offerdesk.module.admin.auth.security.AdminContext;
import com.offerdesk.module.user.account.mapper.UserMapper;
import com.offerdesk.module.user.account.service.DesensitizeService;
import com.offerdesk.module.user.ai.service.AiUsageService;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 助手编排：限流、预算、脱敏、用量、审计和失败路径。
 */
@ExtendWith(MockitoExtension.class)
class AdminAssistantServiceImplTest {

    @Mock
    private AdminAssistantContextService contextService;
    @Mock
    private AiClient aiClient;
    @Mock
    private AiUsageService aiUsageService;
    @Mock
    private RateLimitService rateLimitService;
    @Mock
    private AdminAuditService adminAuditService;
    @Mock
    private SystemSettingsService systemSettingsService;
    @Mock
    private UserMapper userMapper;

    private AdminAssistantServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new AdminAssistantServiceImpl(contextService, aiClient, aiUsageService,
                rateLimitService, adminAuditService, systemSettingsService,
                new DesensitizeService(userMapper), new ObjectMapper());
        AdminContext.set(1L, 1L, "ops@test.local", List.of("OPS_ADMIN"),
                Set.of("assistant.use", "user.read", "parse.read", "match.read"));
        org.mockito.Mockito.lenient().when(systemSettingsService.externalParseEnabled()).thenReturn(true);
    }

    @AfterEach
    void tearDown() {
        AdminContext.clear();
    }

    @Test
    void chatMasksQuestionRecordsUsageAndAudits() {
        AssistantContext context = new AssistantContext("OVERVIEW", null,
                Map.of("kpis", Map.of("parse_success_rate", "0.75")));
        when(contextService.build("OVERVIEW", null)).thenReturn(context);
        when(aiClient.available()).thenReturn(true);
        when(aiClient.model()).thenReturn("deepseek-chat");
        when(aiClient.completeWithUsage(anyString(), anyString(), eq(1000)))
                .thenReturn(new AiClient.AiCompletion("结论：解析成功率偏低。", 120, 60, 350));
        when(aiUsageService.costOf(any(AiClient.AiCompletion.class)))
                .thenReturn(new BigDecimal("0.0012"));

        AssistantChatVO result = service.chat(new AssistantChatRequest(
                "最近 7 天为什么成功率低？联系 13800138000", "OVERVIEW", null), "127.0.0.1");

        assertEquals("结论：解析成功率偏低。", result.answer());
        assertEquals("OVERVIEW", result.contextType());
        assertEquals("deepseek-chat", result.model());
        assertEquals(120, result.tokensIn());
        assertEquals(60, result.tokensOut());
        assertEquals(new BigDecimal("0.0012"), result.costCny());

        ArgumentCaptor<String> userPrompt = ArgumentCaptor.forClass(String.class);
        verify(aiClient).completeWithUsage(anyString(), userPrompt.capture(), eq(1000));
        assertTrue(userPrompt.getValue().contains("[手机号已脱敏]"));
        assertFalse(userPrompt.getValue().contains("13800138000"));
        assertTrue(userPrompt.getValue().contains("parse_success_rate"));

        verify(rateLimitService).checkStrict("admin-assistant:1", 10, Duration.ofMinutes(1));
        verify(aiUsageService).record(eq(1L), eq("ADMIN_CHAT"), eq(0L), eq("deepseek-chat"),
                any(AiClient.AiCompletion.class), eq(true), isNull());
        verify(adminAuditService).log(isNull(), eq("ASSISTANT_CHAT"), eq("ASSISTANT"), isNull(),
                eq("SUCCESS"), anyMap(), eq("127.0.0.1"));
    }

    @Test
    void aiFailureIsRecordedAndAuditedThenRethrown() {
        AssistantContext context = new AssistantContext("MATCH", 9L,
                Map.of("report", Map.of("score", 62)));
        when(contextService.build("MATCH", 9L)).thenReturn(context);
        when(aiClient.available()).thenReturn(true);
        when(aiClient.model()).thenReturn("deepseek-chat");
        when(aiClient.completeWithUsage(anyString(), anyString(), anyInt()))
                .thenThrow(new AiUnavailableException("模型调用失败"));

        assertThrows(AiUnavailableException.class, () -> service.chat(
                new AssistantChatRequest("解释这个分数", "MATCH", 9L), "127.0.0.1"));

        verify(aiUsageService).recordFailure(eq(1L), eq("ADMIN_CHAT"), eq(9L),
                eq("deepseek-chat"), org.mockito.ArgumentMatchers.anyLong(), eq("AI_UNAVAILABLE"));
        verify(adminAuditService).log(isNull(), eq("ASSISTANT_CHAT"), eq("ASSISTANT"), eq(9L),
                eq("FAILED"), anyMap(), eq("127.0.0.1"));
    }

    @Test
    void externalAiSwitchOffBlocksModelCall() {
        when(aiClient.available()).thenReturn(true);
        when(systemSettingsService.externalParseEnabled()).thenReturn(false);

        assertThrows(AiUnavailableException.class, () -> service.chat(
                new AssistantChatRequest("解释这个分数", "MATCH", 9L), "127.0.0.1"));

        verify(aiClient, never()).completeWithUsage(anyString(), anyString(), anyInt());
        verify(contextService, never()).build(anyString(), any());
    }

    @Test
    void budgetExhaustionBlocksModelCall() {
        org.mockito.Mockito.doThrow(new com.offerdesk.common.api.BizException(
                com.offerdesk.common.api.ErrorCode.AI_BUDGET_EXCEEDED))
                .when(aiUsageService).requireBudget();

        assertThrows(com.offerdesk.common.api.BizException.class, () -> service.chat(
                new AssistantChatRequest("解释这个分数", "MATCH", 9L), "127.0.0.1"));

        verify(aiClient, never()).completeWithUsage(anyString(), anyString(), anyInt());
        verify(contextService, never()).build(anyString(), any());
    }

    @Test
    void statusReportsBudgetWithoutLeakingSecretFields() {
        when(aiClient.enabled()).thenReturn(true);
        when(aiClient.available()).thenReturn(true);
        when(aiClient.apiKeyConfigured()).thenReturn(true);
        when(aiClient.model()).thenReturn("deepseek-chat");
        when(systemSettingsService.modelDailyBudgetCny()).thenReturn(new BigDecimal("200"));
        when(aiUsageService.spentToday()).thenReturn(new BigDecimal("3.50"));

        var status = service.status();

        assertEquals(new BigDecimal("196.50"), status.remainingCny());
        assertEquals(10, status.rateLimitPerMinute());
        assertTrue(status.apiKeyConfigured());
    }
}
