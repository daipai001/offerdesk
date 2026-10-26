package com.offerdesk.entity;

import java.time.LocalDateTime;

/**
 * deletion_requests 表映射。冷静期 7 天，期内可撤销。
 */
public class DeletionRequestEntity {

    public Long id;
    public Long userId;
    public String status;
    public String reason;
    public LocalDateTime purgeAt;
    public LocalDateTime processedAt;
    public LocalDateTime createdAt;
    public LocalDateTime updatedAt;
}
