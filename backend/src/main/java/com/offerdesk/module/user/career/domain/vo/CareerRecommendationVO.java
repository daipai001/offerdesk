package com.offerdesk.module.user.career.domain.vo;

import java.util.List;

/** 用户的方向匹配结果。 */
public record CareerRecommendationVO(String resumeName, int itemCount, int evidenceCount,
        boolean evidenceReady, List<CareerDirectionMatchVO> items,
        List<CareerWeeklyActionVO> weeklyActions) {
}
