package com.offerdesk.module.admin.admins.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 重置管理员口令（扩展端点 POST /admin/admins/{id}/password，权限 admin.manage）。
 *
 * <p>成功后会清空失败计数与锁定时间；口令本身不写日志、不进审计。
 */
public record AdminPasswordResetRequest(
        @NotBlank(message = "password 必填")
        @Size(min = 12, max = 72, message = "password 长度必须在 12 到 72 之间") String password) {
}
