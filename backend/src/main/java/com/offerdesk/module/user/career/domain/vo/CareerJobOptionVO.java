package com.offerdesk.module.user.career.domain.vo;

import java.util.List;

/** 三级岗位选择器里的具体岗位摘要。 */
public record CareerJobOptionVO(String id, String title, String company, String city,
        String salaryRange, Integer matchScore, String decision, String parseStatus,
        String familyCode, String directionCode, boolean directionPending, boolean ready,
        String recommendationLabel, String recommendationText, String recommendationReason,
        List<String> recommendationGaps) {
}
