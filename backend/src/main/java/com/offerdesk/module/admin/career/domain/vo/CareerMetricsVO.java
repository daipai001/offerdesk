package com.offerdesk.module.admin.career.domain.vo;

import java.math.BigDecimal;
import java.util.List;

/** 职业方向转化漏斗。 */
public record CareerMetricsVO(int days, long pageViews, long pageUsers, long pickerViews,
        long reportGenerates, long optimizeStarts, long applications, long feedbacks,
        BigDecimal pickerRate, BigDecimal reportRate, BigDecimal optimizeRate,
        BigDecimal applicationRate, List<CareerMetricDirectionVO> directions,
        List<CareerMetricDailyVO> daily) {
}
