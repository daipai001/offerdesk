package com.offerdesk.admin.vo;

/** 单方向转化数据。 */
public record CareerMetricDirectionVO(String directionCode, String directionName,
        long pageViews, long pickerViews, long reports, long applications, long feedbacks) {
}
