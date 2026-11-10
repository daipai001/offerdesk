package com.offerdesk.module.user.job.domain.vo;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.math.BigDecimal;

/**
 * 岗位要求项。sourceStart/sourceEnd 指向 jdRaw 的原文区间，
 * confidence 表示规则解析的可信度，便于前端提示“需人工确认”。
 */
@JsonInclude(JsonInclude.Include.ALWAYS)
public record RequirementVO(
        String id,
        String content,
        String reqType,
        boolean soft,
        int weight,
        BigDecimal confidence,
        Integer sourceStart,
        Integer sourceEnd) {
}
