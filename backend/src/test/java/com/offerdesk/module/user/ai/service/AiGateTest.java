package com.offerdesk.module.user.ai.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

import com.offerdesk.common.api.BizException;
import com.offerdesk.common.api.ErrorCode;
import com.offerdesk.module.user.ai.service.AiConsentService;
import com.offerdesk.common.settings.service.SystemSettingsService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import com.offerdesk.common.api.BizException;
import com.offerdesk.common.api.ErrorCode;
import com.offerdesk.common.ai.AiClient;
import com.offerdesk.common.ai.AiVisionClient;
import com.offerdesk.common.settings.service.SystemSettingsService;

@ExtendWith(MockitoExtension.class)
class AiGateTest {

    @Mock
    private SystemSettingsService settings;
    @Mock
    private AiClient aiClient;
    @Mock
    private AiVisionClient visionClient;
    @Mock
    private AiConsentService consent;
    @Mock
    private AiUsageService usage;

    private AiGate gate;

    @BeforeEach
    void setUp() {
        gate = new AiGate(settings, aiClient, visionClient, consent, usage);
    }

    @Test
    void textAvailableRequiresGlobalSwitchConsentAndBudget() {
        when(settings.externalParseEnabled()).thenReturn(true);
        when(aiClient.available()).thenReturn(true);
        when(consent.enabled(9L)).thenReturn(true);
        when(usage.budgetExhausted()).thenReturn(false);
        assertTrue(gate.textAvailable(9L));

        when(settings.externalParseEnabled()).thenReturn(false);
        assertFalse(gate.textAvailable(9L));
    }

    @Test
    void requireTextReportsBudgetExhausted() {
        when(settings.externalParseEnabled()).thenReturn(true);
        when(aiClient.available()).thenReturn(true);
        org.mockito.Mockito.doThrow(new BizException(ErrorCode.AI_BUDGET_EXCEEDED, "budget"))
                .when(usage).requireBudget();

        BizException ex = assertThrows(BizException.class, () -> gate.requireText(9L));
        org.junit.jupiter.api.Assertions.assertEquals(ErrorCode.AI_BUDGET_EXCEEDED, ex.errorCode());
    }

    @Test
    void requireTextRejectsWhenGlobalSwitchOff() {
        when(settings.externalParseEnabled()).thenReturn(false);
        BizException ex = assertThrows(BizException.class, () -> gate.requireText(9L));
        org.junit.jupiter.api.Assertions.assertEquals(ErrorCode.MODEL_UNAVAILABLE, ex.errorCode());
    }
}
