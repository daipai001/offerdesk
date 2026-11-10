package com.offerdesk.module.admin.matches.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 匹配报告复核请求。
 * review_status 只允许 PENDING / REVIEWED / FLAGGED；note 是复核备注，写进审计。
 */
public record MatchReviewRequest(
        @NotBlank(message = "review_status 必填") String reviewStatus,
        @Size(max = 255, message = "note 最长 255 字") String note) {
}