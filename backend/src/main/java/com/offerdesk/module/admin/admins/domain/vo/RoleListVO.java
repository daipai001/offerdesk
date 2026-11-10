package com.offerdesk.module.admin.admins.domain.vo;

import java.util.List;

/**
 * 角色选项列表（GET /admin/roles 的 { items } 外壳）。
 */
public record RoleListVO(List<RoleVO> items) {
}
