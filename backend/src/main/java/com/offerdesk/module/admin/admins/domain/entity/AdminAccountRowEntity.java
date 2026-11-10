package com.offerdesk.module.admin.admins.domain.entity;

import java.time.LocalDateTime;

/**
 * 管理端账号列表行（admin_users + 角色码聚合）。
 */
public class AdminAccountRowEntity {

    public long id;
    public String email;
    public String displayName;
    public String status;
    public Boolean mfaEnabled;
    /** GROUP_CONCAT 的角色码，逗号分隔。 */
    public String roleCodes;
    public LocalDateTime lastLoginAt;
    public LocalDateTime createdAt;
}