package com.offerdesk.module.user.resume.domain.vo;

/**
 * 批量删除能力条目的结果。只统计实际删除成功的条数。
 */
public record ResumeBatchDeleteResponse(int deleted) {
}
