package com.offerdesk.module.admin.settings.controller;

import com.offerdesk.module.admin.settings.domain.dto.AdminSettingsPatch;
import com.offerdesk.module.admin.settings.domain.dto.SettingsActionRequest;
import com.offerdesk.module.admin.auth.security.AdminPermission;
import com.offerdesk.module.admin.settings.service.AdminSettingsService;
import com.offerdesk.module.admin.settings.domain.vo.AdminBackupVO;
import com.offerdesk.module.admin.settings.domain.vo.AdminSettingsVO;
import com.offerdesk.common.api.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.offerdesk.module.admin.auth.security.AdminPermissions;
/**
 * 管理端系统设置接口（契约 tag: admin-settings）。
 *
 * <p>读要 settings.read；改设置与危险操作要 settings.update。
 * 危险操作必须带 confirm_text=确认执行，且只做关闭类动作（恢复走 PATCH）。
 */
@RestController
@RequestMapping("/admin/settings")
public class AdminSettingsController {

    private final AdminSettingsService adminSettingsService;

    public AdminSettingsController(AdminSettingsService adminSettingsService) {
        this.adminSettingsService = adminSettingsService;
    }

    @GetMapping
    @AdminPermission(AdminPermissions.SETTINGS_READ)
    public ApiResponse<AdminSettingsVO> read() {
        return ApiResponse.ok(adminSettingsService.read());
    }

    @PatchMapping
    @AdminPermission(AdminPermissions.SETTINGS_UPDATE)
    public ApiResponse<AdminSettingsVO> patch(@RequestBody AdminSettingsPatch patch,
            HttpServletRequest httpRequest) {
        return ApiResponse.ok(adminSettingsService.patch(patch, httpRequest.getRemoteAddr()));
    }

    @PostMapping("/actions")
    @AdminPermission(AdminPermissions.SETTINGS_UPDATE)
    public ApiResponse<AdminSettingsVO> action(@Valid @RequestBody SettingsActionRequest request,
            HttpServletRequest httpRequest) {
        return ApiResponse.ok(adminSettingsService.action(request.action(), request.confirmText(),
                httpRequest.getRemoteAddr()));
    }

    @GetMapping("/backups")
    @AdminPermission(AdminPermissions.SETTINGS_READ)
    public ApiResponse<AdminBackupVO> backups() {
        return ApiResponse.ok(adminSettingsService.backups());
    }

    @PostMapping("/backups")
    @AdminPermission(AdminPermissions.SETTINGS_UPDATE)
    public ApiResponse<AdminBackupVO> backupNow(HttpServletRequest httpRequest) {
        return ApiResponse.ok(adminSettingsService.backupNow(httpRequest.getRemoteAddr()));
    }
}