package com.offerdesk.module.admin.admins.controller;

import com.offerdesk.module.admin.auth.security.AdminPermission;
import com.offerdesk.module.admin.admins.service.AdminAccountService;
import com.offerdesk.module.admin.admins.domain.vo.RoleListVO;
import com.offerdesk.common.api.ApiResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.offerdesk.module.admin.auth.security.AdminPermissions;
/**
 * 角色选项（扩展端点 GET /admin/roles，权限 admin.read）。
 *
 * <p>只给前端角色多选用的 code / name / description / 权限数量，
 * 不返回权限明细；权限明细仍以 /admin/me 的 permissions 为准。
 */
@RestController
@RequestMapping("/admin/roles")
public class AdminRolesController {

    private final AdminAccountService adminAccountService;

    public AdminRolesController(AdminAccountService adminAccountService) {
        this.adminAccountService = adminAccountService;
    }

    @GetMapping
    @AdminPermission(AdminPermissions.ADMIN_READ)
    public ApiResponse<RoleListVO> list() {
        return ApiResponse.ok(adminAccountService.roles());
    }
}
