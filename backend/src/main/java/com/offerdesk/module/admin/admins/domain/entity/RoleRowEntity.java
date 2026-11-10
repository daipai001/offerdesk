package com.offerdesk.module.admin.admins.domain.entity;

/**
 * 角色选项行（admin_roles + 权限数），供前端角色多选下拉使用。
 */
public class RoleRowEntity {

    public String code;
    public String name;
    public String description;
    public Integer permissionCount;
}
