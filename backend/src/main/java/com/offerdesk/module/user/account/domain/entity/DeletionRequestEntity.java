package com.offerdesk.module.user.account.domain.entity;

import java.time.LocalDateTime;

/**
 * deletion_requests 表映射。用户端注销为立即删除，工单只保留脱敏记录用于审计。
 */
public class DeletionRequestEntity {

    public Long id;
    public Long userId;
    public String status;
    public String reason;
    public String previousUserStatus;
    public LocalDateTime purgeAt;
    public LocalDateTime processedAt;
    public LocalDateTime createdAt;
    public LocalDateTime updatedAt;
}
