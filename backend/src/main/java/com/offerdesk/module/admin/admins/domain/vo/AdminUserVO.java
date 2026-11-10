package com.offerdesk.module.admin.admins.domain.vo;

import com.offerdesk.module.admin.admins.domain.entity.AdminAccountRowEntity;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.List;

/**
 * 管理员账号出参（契约 AdminUser）：不含口令哈希、MFA 密钥等任何敏感列。
 */
public record AdminUserVO(
        String id,
        String email,
        String displayName,
        String status,
        List<String> roles,
        boolean mfaEnabled,
        OffsetDateTime lastLoginAt,
        OffsetDateTime createdAt) {

    public static AdminUserVO of(AdminAccountRowEntity row) {
        List<String> roles = row.roleCodes == null || row.roleCodes.isBlank()
                ? List.of()
                : Arrays.stream(row.roleCodes.split(",")).toList();
        return new AdminUserVO(
                Long.toString(row.id),
                row.email,
                row.displayName,
                row.status,
                roles,
                Boolean.TRUE.equals(row.mfaEnabled),
                row.lastLoginAt == null ? null : row.lastLoginAt.atOffset(java.time.ZoneOffset.UTC),
                row.createdAt == null ? null : row.createdAt.atOffset(java.time.ZoneOffset.UTC));
    }
}