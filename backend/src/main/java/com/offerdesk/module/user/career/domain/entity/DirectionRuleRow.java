package com.offerdesk.module.user.career.domain.entity;

/** 岗位方向分类规则行：一条关键词属于哪个方向、哪个大类、第几优先。 */
public class DirectionRuleRow {

    public String directionCode;
    public String familyCode;
    public String keyword;
    public Integer priority;
}
