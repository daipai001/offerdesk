package com.offerdesk.module.admin.career.domain.vo;

/** 单方向转化数据。 */
public record CareerMetricDirectionVO(String directionCode, String directionName,
        long capabilityViews, long directionSelects, long reports, long applications,
        long feedbacks) {
}
