package com.offerdesk.module.admin.requests.domain.entity;

import java.time.LocalDateTime;

/**
 * deletion_requests 行：既作插入载体（MyBatis 回填 id），也作查询结果。
 *
 * <p>user_id 允许为 null —— 用户清理后工单保留为脱敏记录（见 purge_user 存储过程）。
 */
public class DeletionRowEntity {

    public long id;
    public Long userId;
    public String userName;
    public String status;
    public String reason;
    public String previousUserStatus;
    public String requestedByAdmin;
    public Long requestedByAdminId;
    public LocalDateTime purgeAt;
    public String processedByAdmin;
    public LocalDateTime processedAt;
    public LocalDateTime createdAt;
}