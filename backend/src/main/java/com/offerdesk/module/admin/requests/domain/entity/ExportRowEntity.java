package com.offerdesk.module.admin.requests.domain.entity;

import java.time.LocalDateTime;

/**
 * exports 行：既作插入载体（MyBatis 回填 id），也作查询结果（带用户昵称与经办管理员邮箱）。
 *
 * <p>注意 exports 表没有「文件字节数」列，契约里的 size_bytes 恒为 null。
 */
public class ExportRowEntity {

    public long id;
    public Long userId;
    public String userName;
    public String scope;
    public String format;
    public String status;
    public String errorType;
    public String fileKey;
    public String requestedByAdmin;
    public Long requestedByAdminId;
    public LocalDateTime createdAt;
    public LocalDateTime expiresAt;
    public LocalDateTime deliveredAt;
}