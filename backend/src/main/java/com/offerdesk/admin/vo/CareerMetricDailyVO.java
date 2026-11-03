package com.offerdesk.admin.vo;

/** 按天漏斗数据。 */
public record CareerMetricDailyVO(String date, long pageViews, long reports, long applications) {
}
