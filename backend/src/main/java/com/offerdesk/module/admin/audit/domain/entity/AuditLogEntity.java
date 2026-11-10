package com.offerdesk.module.admin.audit.domain.entity;

import java.time.LocalDateTime;
import com.offerdesk.module.admin.audit.mapper.AdminAuditMapper;

/**
 * audit_logs 行映射。
 *
 * <p>meta 保留 JSON 原文，出参前再解析成 Map；写审计时不经过本实体（见 AdminAuditMapper）。
 */
public class AuditLogEntity {

    public long id;
    public Long userId;
    public Long adminId;
    public String adminRole;
    public String actorType;
    public String action;
    public String resourceType;
    public Long resourceId;
    public String requestId;
    public String ip;
    public String result;
    public String meta;
    public LocalDateTime createdAt;
    /** 关联 admin_users.email；只有审计列表/详情查询会填充，其余查询为 null。 */
    public String actorEmail;
}