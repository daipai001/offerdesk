package com.offerdesk.module.user.match.domain.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 用户人工修正单条要求的判定结果。
 *
 * <p>只允许 MET / PARTIAL / MISSING / UNKNOWN；服务端会重新计算覆盖度、原始分和封顶分。</p>
 */
public record MatchItemJudgementRequest(
        @NotBlank(message = "judgement 不能为空") String judgement) {
}
