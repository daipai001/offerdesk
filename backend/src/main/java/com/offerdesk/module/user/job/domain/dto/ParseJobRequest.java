package com.offerdesk.module.user.job.domain.dto;
/**
 * 触发岗位解析请求，force 为 true 时覆盖已有要求项。
 */
public record ParseJobRequest(String engine, Boolean force) {
}
