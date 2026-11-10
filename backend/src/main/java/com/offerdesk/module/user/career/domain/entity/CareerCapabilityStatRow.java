package com.offerdesk.module.user.career.domain.entity;

import java.math.BigDecimal;

/**
 * 公共岗位能力统计行：标题簇、方向、职业大类或人工基线共用。
 * 基线行只有 code/name/tier，观察统计行才带样本量与频率。
 */
public class CareerCapabilityStatRow {

    public String code;
    public String name;
    public Integer sampleCount;
    public Integer mustCount;
    public BigDecimal frequency;
    public BigDecimal importanceAvg;
    public String tier;
}
