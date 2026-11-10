package com.offerdesk.module.admin.admins.domain.dto;

import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * 修改管理员（扩展端点 PATCH /admin/admins/{id}，权限 admin.manage）。
 *
 * <p>局部更新：字段为 null 表示不修改。邮箱创建后不可修改（身份与审计稳定性）。
 * 角色、状态是否允许修改由 Service 按 B3 安全护栏判定。
 */
public record AdminUpdateRequest(
        @Size(max = 64, message = "display_name 最长 64 字") String displayName,
        @Size(max = 3, message = "roles 最多 3 个") List<String> roles,
        String status) {
}
