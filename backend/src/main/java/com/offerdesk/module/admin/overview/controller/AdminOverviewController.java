package com.offerdesk.module.admin.overview.controller;

import com.offerdesk.module.admin.auth.security.AdminPermission;
import com.offerdesk.module.admin.overview.service.AdminOverviewService;
import com.offerdesk.module.admin.overview.domain.vo.OverviewVO;
import com.offerdesk.common.api.ApiResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.offerdesk.module.admin.auth.security.AdminPermissions;
/**
 * 管理端运营总览（契约 tag: admin-overview）。
 *
 * <p>不传 from/to 时默认最近 7 天；区间最长 90 天。
 * 权限沿用 user.read（所有运营角色都具备），避免为单个读接口新增权限码。
 */
@RestController
@RequestMapping("/admin/overview")
public class AdminOverviewController {

    private final AdminOverviewService adminOverviewService;

    public AdminOverviewController(AdminOverviewService adminOverviewService) {
        this.adminOverviewService = adminOverviewService;
    }

    @GetMapping
    @AdminPermission(AdminPermissions.USER_READ)
    public ApiResponse<OverviewVO> overview(
            @RequestParam(value = "from", required = false) String from,
            @RequestParam(value = "to", required = false) String to) {
        return ApiResponse.ok(adminOverviewService.overview(from, to));
    }
}