package com.offerdesk.module.user.ai.service;

import com.offerdesk.common.api.BizException;
import com.offerdesk.common.api.ErrorCode;
import com.offerdesk.common.ai.config.AiProperties;
import com.offerdesk.common.observability.mapper.AnalyzerLogMapper;
import com.offerdesk.common.settings.service.SystemSettingsService;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import com.offerdesk.common.web.RequestContext;
import com.offerdesk.common.ai.AiClient;

/**
 * AI 用量与预算：所有模型调用统一在这里计算费用、落 analyzer_logs 并拦截预算。
 *
 * <p>费用按 token 单价估算，单价来自 {@code offerdesk.ai.input-price-per-million-cny}
 * 和 {@code output-price-per-million-cny}；预算来自管理端“每日预算告警”，
 * 但现在它是硬上限：达到上限后显式调用报错，自动模式回退规则。
 */
@Service
public class AiUsageService {

    private static final Logger log = LoggerFactory.getLogger(AiUsageService.class);
    private static final BigDecimal MILLION = BigDecimal.valueOf(1_000_000L);
    private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(4, RoundingMode.HALF_UP);

    private final AnalyzerLogMapper analyzerLogMapper;
    private final SystemSettingsService systemSettingsService;
    private final AiProperties aiProperties;

    public AiUsageService(AnalyzerLogMapper analyzerLogMapper,
            SystemSettingsService systemSettingsService, AiProperties aiProperties) {
        this.analyzerLogMapper = analyzerLogMapper;
        this.systemSettingsService = systemSettingsService;
        this.aiProperties = aiProperties;
    }

    public BigDecimal costOf(int tokensIn, int tokensOut) {
        BigDecimal input = BigDecimal.valueOf(Math.max(0, tokensIn))
                .multiply(aiProperties.getInputPricePerMillionCny())
                .divide(MILLION, 8, RoundingMode.HALF_UP);
        BigDecimal output = BigDecimal.valueOf(Math.max(0, tokensOut))
                .multiply(aiProperties.getOutputPricePerMillionCny())
                .divide(MILLION, 8, RoundingMode.HALF_UP);
        return input.add(output).setScale(4, RoundingMode.HALF_UP);
    }

    public BigDecimal costOf(AiClient.AiCompletion completion) {
        return completion == null ? ZERO : costOf(completion.tokensIn(), completion.tokensOut());
    }

    /** 当天（UTC）全平台模型费用。 */
    public BigDecimal spentToday() {
        BigDecimal value = analyzerLogMapper.sumCostSince(LocalDate.now(ZoneOffset.UTC).atStartOfDay());
        return value == null ? ZERO : value.setScale(4, RoundingMode.HALF_UP);
    }

    public boolean budgetExhausted() {
        BigDecimal budget = systemSettingsService.modelDailyBudgetCny();
        return budget != null && budget.signum() > 0 && spentToday().compareTo(budget) >= 0;
    }

    public void requireBudget() {
        BigDecimal budget = systemSettingsService.modelDailyBudgetCny();
        if (budget != null && budget.signum() > 0 && spentToday().compareTo(budget) >= 0) {
            throw new BizException(ErrorCode.AI_BUDGET_EXCEEDED,
                    "今日 AI 预算已用完（预算 ¥" + budget.stripTrailingZeros().toPlainString()
                            + "），请稍后再试或联系管理员调整预算");
        }
    }

    public void record(long userId, String scene, long targetId, String model,
            AiClient.AiCompletion completion, boolean success, String errorType) {
        int tokensIn = completion == null ? 0 : Math.max(0, completion.tokensIn());
        int tokensOut = completion == null ? 0 : Math.max(0, completion.tokensOut());
        long latencyMs = completion == null ? 0 : Math.max(0, completion.latencyMs());
        record(userId, scene, targetId, model, tokensIn, tokensOut, latencyMs, success, errorType);
    }

    public void recordFailure(long userId, String scene, long targetId, String model,
            long latencyMs, String errorType) {
        record(userId, scene, targetId, model, 0, 0, latencyMs, false, errorType);
    }

    public void record(long userId, String scene, long targetId, String model,
            int tokensIn, int tokensOut, long latencyMs, boolean success, String errorType) {
        try {
            int safeLatency = (int) Math.min(Integer.MAX_VALUE, Math.max(0, latencyMs));
            String safeError = errorType == null || errorType.length() <= 32
                    ? errorType : errorType.substring(0, 32);
            analyzerLogMapper.insert(userId, scene, targetId, "LLM", success, safeLatency,
                    Math.max(0, tokensIn), Math.max(0, tokensOut), safeError,
                    costOf(tokensIn, tokensOut), 0, null,
                    com.offerdesk.common.web.RequestContext.currentRequestId());
        } catch (RuntimeException ex) {
            // 用量日志写失败不能反向阻断已经完成的模型调用，但必须告警
            log.warn("write ai usage log failed, user_id={}, scene={}: {}", userId, scene, ex.getMessage());
        }
    }
}
