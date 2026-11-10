package com.offerdesk.module.admin.admins.domain.vo;

import java.util.List;

/**
 * 管理员账号列表出参（契约 /admin/admins 的 { items } 外壳）。
 */
public record AdminUserListVO(List<AdminUserVO> items) {
}