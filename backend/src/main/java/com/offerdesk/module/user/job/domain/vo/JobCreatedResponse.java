package com.offerdesk.module.user.job.domain.vo;

import java.time.LocalDateTime;

/**
 * 新建岗位后返回的摘要。导入页面拿到 id 后直接跳转岗位详情。
 */
public record JobCreatedResponse(String id, String parseStatus, LocalDateTime createdAt, int version) {
}
