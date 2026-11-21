package com.offerdesk.module.admin.users.controller;

import com.offerdesk.module.admin.requests.domain.dto.DeletionCreateRequest;
import com.offerdesk.module.admin.requests.domain.dto.ExportCreateRequest;
import com.offerdesk.module.admin.users.domain.dto.UserStatusUpdateRequest;
import com.offerdesk.module.admin.auth.security.AdminPermission;
import com.offerdesk.module.admin.users.service.AdminUsersService;
import com.offerdesk.module.admin.requests.domain.vo.DeletionRequestVO;
import com.offerdesk.module.admin.requests.domain.vo.ExportRequestVO;
import com.offerdesk.module.admin.users.domain.vo.UserDetailVO;
import com.offerdesk.module.admin.users.domain.vo.UserPageVO;
import com.offerdesk.module.admin.users.domain.vo.UserSummaryVO;
import com.offerdesk.common.api.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import com.offerdesk.module.admin.auth.security.AdminAuthInterceptor;

import com.offerdesk.module.admin.auth.security.AdminPermissions;
/**
 * 管理端用户与账号状态接口（契约 tag: admin-users）。
 *
 * <p>每个方法都显式声明权限码，由 AdminAuthInterceptor 强制校验；
 * 出参一律脱敏，不返回简历、JD 全文与模型请求原文。
 * ip 从请求对象取，交给 Service 写审计，不作为接口参数暴露。
 */
@RestController
@RequestMapping("/admin/users")
public class AdminUsersController {

    private final AdminUsersService adminUsersService;

    public AdminUsersController(AdminUsersService adminUsersService) {
        this.adminUsersService = adminUsersService;
    }

    @GetMapping
    @AdminPermission(AdminPermissions.USER_READ)
    public ApiResponse<UserPageVO> list(
            @RequestParam(value = "q", required = false) String q,
            @RequestParam(value = "openid", required = false) String openid,
            @RequestParam(value = "status", required = false) String status,
            @RequestParam(value = "consent", required = false) String consent,
            @RequestParam(value = "cursor", required = false) String cursor,
            @RequestParam(value = "limit", required = false) Integer limit,
            @RequestParam(value = "offset", required = false) Integer offset) {
        return ApiResponse.ok(adminUsersService.list(q, openid, status, consent, cursor, limit, offset));
    }

    @GetMapping("/{id}")
    @AdminPermission(AdminPermissions.USER_READ)
    public ApiResponse<UserDetailVO> detail(@PathVariable("id") long id) {
        return ApiResponse.ok(adminUsersService.detail(id));
    }

    @PatchMapping("/{id}/status")
    @AdminPermission(AdminPermissions.USER_STATUS)
    public ApiResponse<UserSummaryVO> updateStatus(@PathVariable("id") long id,
            @Valid @RequestBody UserStatusUpdateRequest request, HttpServletRequest httpRequest) {
        return ApiResponse.ok(adminUsersService.updateStatus(id, request.status(), request.reason(),
                httpRequest.getRemoteAddr()));
    }

    @PostMapping("/{id}/exports")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @AdminPermission(AdminPermissions.USER_EXPORT)
    public ApiResponse<ExportRequestVO> createExport(@PathVariable("id") long id,
            @RequestBody(required = false) ExportCreateRequest request, HttpServletRequest httpRequest) {
        String format = request == null ? null : request.format();
        return ApiResponse.ok(adminUsersService.createExport(id, format, httpRequest.getRemoteAddr()));
    }

    @PostMapping("/{id}/deletions")
    @ResponseStatus(HttpStatus.CREATED)
    @AdminPermission(AdminPermissions.USER_DELETE)
    public ApiResponse<DeletionRequestVO> createDeletion(@PathVariable("id") long id,
            @RequestBody(required = false) DeletionCreateRequest request, HttpServletRequest httpRequest) {
        String reason = request == null ? null : request.reason();
        return ApiResponse.ok(adminUsersService.createDeletion(id, reason, httpRequest.getRemoteAddr()));
    }
}