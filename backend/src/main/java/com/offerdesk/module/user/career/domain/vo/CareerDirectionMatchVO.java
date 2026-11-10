package com.offerdesk.module.user.career.domain.vo;

import java.math.BigDecimal;
import java.util.List;

/**
 * 方向匹配结论。样本量属于公共库内部口径，用户端不返回；
 * capabilityMode=OBSERVED 时使用真实统计，BASELINE 时标记为「基础参考」。
 */
public record CareerDirectionMatchVO(String directionCode, String directionName,
        String familyCode, String familyName, String category, String categoryLabel,
        int score, BigDecimal confidence, String confidenceLabel,
        String capabilityMode, boolean accumulating,
        int coreCovered, int coreTotal, int importantCovered, int importantTotal,
        int userJobCount, String feedback, List<String> reasons, List<String> strengths,
        List<CareerGapVO> gaps, List<CareerNeighborVO> neighbors) {
}
