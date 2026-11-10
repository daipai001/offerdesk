package com.offerdesk.module.admin.admins.controller;

import com.offerdesk.module.admin.admins.domain.dto.AdminCreateRequest;
import com.offerdesk.module.admin.admins.domain.dto.AdminPasswordResetRequest;
import com.offerdesk.module.admin.admins.domain.dto.AdminUpdateRequest;
import com.offerdesk.module.admin.auth.security.AdminPermission;
import com.offerdesk.module.admin.admins.service.AdminAccountService;
import com.offerdesk.module.admin.settings.service.AdminSettingsService;
import com.offerdesk.module.admin.admins.domain.vo.AdminUserListVO;
import com.offerdesk.module.admin.admins.domain.vo.AdminUserVO;
import com.offerdesk.common.api.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * 管理端「管理员与角色」接口（契约 /admin/admins，扩展写接口）。
 *
 * <p>读要 admin.read；创建、修改、重置口令、软删除要 admin.manage。
 * 出参永不含口令哈希、MFA 密钥等敏感列。
 * 安全护栏见 AdminAccountService（不能操作自己、至少保留一个 ACTIVE 的 OPS_ADMIN）。
 */
@RestController
@RequestMapping("/admin/admins")
public class AdminAdminsController {

    private final AdminSettingsService adminSettingsService;
    private final AdminAccountService adminAccountService;

    public AdminAdminsController(AdminSettingsService adminSettingsService,
            AdminAccountService adminAccountService) {
        this.adminSettingsService = adminSettingsService;
        this.adminAccountService = adminAccountService;
    }

    @GetMapping
    @AdminPermission("admin.read")
    public ApiResponse<AdminUserListVO> list() {
        return ApiResponse.ok(adminSettingsService.listAdmins());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @AdminPermission("admin.manage")
    public ApiResponse<AdminUserVO> create(@Valid @RequestBody AdminCreateRequest request,
            HttpServletRequest httpRequest) {
        return ApiResponse.ok(adminAccountService.create(request, httpRequest.getRemoteAddr()));
    }

    @PatchMapping("/{id}")
    @AdminPermission("admin.manage")
    public ApiResponse<AdminUserVO> update(@PathVariable("id") long id,
            @Valid @RequestBody AdminUpdateRequest request, HttpServletRequest httpRequest) {
        return ApiResponse.ok(adminAccountService.update(id, request, httpRequest.getRemoteAddr()));
    }

    @PostMapping("/{id}/password")
    @AdminPermission("admin.manage")
    public ApiResponse<AdminUserVO> resetPassword(@PathVariable("id") long id,
            @Valid @RequestBody AdminPasswordResetRequest request, HttpServletRequest httpRequest) {
        return ApiResponse.ok(adminAccountService.resetPassword(id, request.password(),
                httpRequest.getRemoteAddr()));
    }

    /** 重置 MFA：丢手机/密钥轮换时由其他管理员清空绑定并吊销其会话。 */
    @PostMapping("/{id}/mfa/reset")
    @AdminPermission("admin.manage")
    public ApiResponse<AdminUserVO> resetMfa(@PathVariable("id") long id, HttpServletRequest httpRequest) {
        return ApiResponse.ok(adminAccountService.resetMfa(id, httpRequest.getRemoteAddr()));
    }

    @DeleteMapping("/{id}")
    @AdminPermission("admin.manage")
    public ApiResponse<AdminUserVO> delete(@PathVariable("id") long id, HttpServletRequest httpRequest) {
        return ApiResponse.ok(adminAccountService.delete(id, httpRequest.getRemoteAddr()));
    }
}
