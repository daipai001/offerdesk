package com.offerdesk.module.admin.admins.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * 创建管理员（扩展端点 POST /admin/admins，权限 admin.manage）。
 *
 * <p>口令只做长度兜底校验，复杂度、空白与「不等于邮箱/显示名」在 Service 里校验；
 * 口令永不回显、不写日志、不进审计。
 */
public record AdminCreateRequest(
        @NotBlank(message = "email 必填") @Size(max = 255, message = "email 最长 255 字") String email,
        @NotBlank(message = "display_name 必填") @Size(max = 64, message = "display_name 最长 64 字")
        String displayName,
        @NotBlank(message = "password 必填")
        @Size(min = 12, max = 72, message = "password 长度必须在 12 到 72 之间") String password,
        @NotEmpty(message = "roles 至少 1 个") @Size(max = 3, message = "roles 最多 3 个") List<String> roles,
        String status) {
}
