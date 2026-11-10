package com.offerdesk.module.user.application.domain.vo;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import java.util.Map;

/**
 * 投递列表响应。counts 为各状态总数（不受当前筛选影响），用于筛选标签显示数量。
 */
@JsonInclude(JsonInclude.Include.ALWAYS)
public record ApplicationListResponse(
        List<ApplicationSummary> items,
        String nextCursor,
        Map<String, Long> counts) {
}
