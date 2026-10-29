package com.offerdesk.user.vo;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

/**
 * 投递详情响应。allowedTransitions 由后端状态机计算，前端不再维护一份流转规则。
 */
@JsonInclude(JsonInclude.Include.ALWAYS)
public record ApplicationDetailResponse(
        ApplicationSummary application,
        JobSummary job,
        List<InterviewVO> interviews,
        List<ReviewVO> reviews,
        ApplicationEventVO latestEvent,
        List<String> allowedTransitions,
        boolean canRevert) {
}
