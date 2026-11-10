package com.offerdesk.module.admin.career.domain.vo;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** 管理端岗位标题簇摘要。 */
public record CareerClusterVO(String id, String familyCode, String familyName,
        String directionCode, String directionName, String canonicalTitle,
        int sampleCount, BigDecimal confidence, String status, LocalDateTime lastSeenAt,
        long coreCount, long importantCount) {
}
