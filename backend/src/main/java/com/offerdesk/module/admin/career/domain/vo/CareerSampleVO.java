package com.offerdesk.module.admin.career.domain.vo;

import java.time.LocalDateTime;

/** 管理端岗位样本摘要。 */
public record CareerSampleVO(String id, String normalizedTitle, String company, String city,
        String salaryRange, String seniority, String status, LocalDateTime lastSeenAt) {
}
