package com.offerdesk.module.user.ai.service;

import com.offerdesk.common.api.BizException;
import com.offerdesk.common.api.ErrorCode;
import com.offerdesk.common.settings.service.SystemSettingsService;
import org.springframework.stereotype.Service;
import com.offerdesk.common.ai.AiClient;
import com.offerdesk.common.ai.AiVisionClient;

/**
 * AI 统一准入闸门。
 *
 * <p>所有外部模型入口必须先过这里，统一检查：
 * 管理端全局“外部解析”开关、模型可用性、用户授权、当日预算。
 * 自动模式用 {@code available} 判断并回退规则；显式 LLM 用 {@code require} 给出明确错误。
 */
@Service
public class AiGate {

    private final SystemSettingsService systemSettingsService;
    private final AiClient aiClient;
    private final AiVisionClient visionClient;
    private final AiConsentService aiConsentService;
    private final AiUsageService aiUsageService;

    public AiGate(SystemSettingsService systemSettingsService, AiClient aiClient,
            AiVisionClient visionClient, AiConsentService aiConsentService,
            AiUsageService aiUsageService) {
        this.systemSettingsService = systemSettingsService;
        this.aiClient = aiClient;
        this.visionClient = visionClient;
        this.aiConsentService = aiConsentService;
        this.aiUsageService = aiUsageService;
    }

    public boolean textAvailable(long userId) {
        return systemSettingsService.externalParseEnabled()
                && aiClient.available()
                && aiConsentService.enabled(userId)
                && !aiUsageService.budgetExhausted();
    }

    public void requireText(long userId) {
        if (!systemSettingsService.externalParseEnabled()) {
            throw new BizException(ErrorCode.MODEL_UNAVAILABLE,
                    "管理员已关闭外部 AI 解析，当前只能使用规则引擎");
        }
        if (!aiClient.available()) {
            throw new BizException(ErrorCode.MODEL_UNAVAILABLE,
                    "AI 未启用或缺少模型 / 接口地址 / api-key 配置");
        }
        aiConsentService.requireEnabled(userId);
        aiUsageService.requireBudget();
    }

    public boolean visionAvailable(long userId) {
        return systemSettingsService.externalParseEnabled()
                && visionClient.available()
                && aiConsentService.enabled(userId)
                && !aiUsageService.budgetExhausted();
    }

    public void requireVision(long userId) {
        if (!systemSettingsService.externalParseEnabled()) {
            throw new BizException(ErrorCode.MODEL_UNAVAILABLE,
                    "管理员已关闭外部 AI 解析，截图 OCR 暂不可用");
        }
        if (!visionClient.available()) {
            throw new BizException(ErrorCode.MODEL_UNAVAILABLE,
                    "截图 OCR 需要先配置视觉模型：AI_VISION_ENABLED=true、AI_VISION_MODEL 和密钥");
        }
        aiConsentService.requireEnabled(userId);
        aiUsageService.requireBudget();
    }
}
