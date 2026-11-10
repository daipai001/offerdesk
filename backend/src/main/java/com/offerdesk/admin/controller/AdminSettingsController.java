package com.offerdesk.admin.controller;

import com.offerdesk.admin.dto.AdminSettingsPatch;
import com.offerdesk.admin.dto.SettingsActionRequest;
import com.offerdesk.admin.security.AdminPermission;
import com.offerdesk.admin.service.AdminSettingsService;
import com.offerdesk.admin.vo.AdminBackupVO;
import com.offerdesk.admin.vo.AdminSettingsVO;
import com.offerdesk.common.api.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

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
    @AdminPermission("settings.read")
    public ApiResponse<AdminSettingsVO> read() {
        return ApiResponse.ok(adminSettingsService.read());
    }

    @PatchMapping
    @AdminPermission("settings.update")
    public ApiResponse<AdminSettingsVO> patch(@RequestBody AdminSettingsPatch patch,
            HttpServletRequest httpRequest) {
        return ApiResponse.ok(adminSettingsService.patch(patch, httpRequest.getRemoteAddr()));
    }

    @PostMapping("/actions")
    @AdminPermission("settings.update")
    public ApiResponse<AdminSettingsVO> action(@Valid @RequestBody SettingsActionRequest request,
            HttpServletRequest httpRequest) {
        return ApiResponse.ok(adminSettingsService.action(request.action(), request.confirmText(),
                httpRequest.getRemoteAddr()));
    }

    @GetMapping("/backups")
    @AdminPermission("settings.read")
    public ApiResponse<AdminBackupVO> backups() {
        return ApiResponse.ok(adminSettingsService.backups());
    }

    @PostMapping("/backups")
    @AdminPermission("settings.update")
    public ApiResponse<AdminBackupVO> backupNow(HttpServletRequest httpRequest) {
        return ApiResponse.ok(adminSettingsService.backupNow(httpRequest.getRemoteAddr()));
    }
}