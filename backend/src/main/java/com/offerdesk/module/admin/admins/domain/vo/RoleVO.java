package com.offerdesk.module.admin.admins.domain.vo;
import com.offerdesk.module.admin.admins.domain.entity.RoleRowEntity;

/**
 * 角色选项（扩展端点 GET /admin/roles）。
 *
 * <p>只返回角色码、名称、描述与权限数量，不返回权限明细。
 */
public record RoleVO(String code, String name, String description, int permissionCount) {

    public static RoleVO of(com.offerdesk.module.admin.admins.domain.entity.RoleRowEntity row) {
        return new RoleVO(row.code, row.name, row.description,
                row.permissionCount == null ? 0 : row.permissionCount);
    }
}
