package com.offerdesk.module.admin.requests.controller;

import com.offerdesk.module.admin.auth.security.AdminPermission;
import com.offerdesk.module.admin.requests.service.AdminDataRequestService;
import com.offerdesk.module.admin.requests.domain.vo.DeletionPageVO;
import com.offerdesk.module.admin.requests.domain.vo.DeletionRequestVO;
import com.offerdesk.module.admin.requests.domain.vo.ExportPageVO;
import com.offerdesk.module.admin.requests.domain.vo.ExportRequestVO;
import com.offerdesk.common.api.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.offerdesk.module.admin.auth.security.AdminPermissions;
/**
 * 管理端数据工单接口（契约 tag: admin-requests）。
 *
 * <p>读操作要 request.read；重试/交付/批准要 request.process。
 * 删除工单的批准只是转入清理队列，实际物理删除由定时任务执行（接口不直接删数据）。
 */
@RestController
@RequestMapping("/admin/requests")
public class AdminRequestsController {

    private final AdminDataRequestService adminDataRequestService;

    public AdminRequestsController(AdminDataRequestService adminDataRequestService) {
        this.adminDataRequestService = adminDataRequestService;
    }

    // ---------------- 导出工单 ----------------

    @GetMapping("/exports")
    @AdminPermission(AdminPermissions.REQUEST_READ)
    public ApiResponse<ExportPageVO> listExports(
            @RequestParam(value = "status", required = false) String status,
            @RequestParam(value = "cursor", required = false) String cursor,
            @RequestParam(value = "limit", required = false) Integer limit) {
        return ApiResponse.ok(adminDataRequestService.listExports(status, cursor, limit));
    }

    @GetMapping("/exports/{id}")
    @AdminPermission(AdminPermissions.REQUEST_READ)
    public ApiResponse<ExportRequestVO> exportDetail(@PathVariable("id") long id) {
        return ApiResponse.ok(adminDataRequestService.exportDetail(id));
    }

    @PostMapping("/exports/{id}/retry")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @AdminPermission(AdminPermissions.REQUEST_PROCESS)
    public ApiResponse<ExportRequestVO> retryExport(@PathVariable("id") long id,
            HttpServletRequest httpRequest) {
        return ApiResponse.ok(adminDataRequestService.retryExport(id, httpRequest.getRemoteAddr()));
    }

    @PostMapping("/exports/{id}/deliver")
    @AdminPermission(AdminPermissions.REQUEST_PROCESS)
    public ApiResponse<ExportRequestVO> deliverExport(@PathVariable("id") long id,
            HttpServletRequest httpRequest) {
        return ApiResponse.ok(adminDataRequestService.deliverExport(id, httpRequest.getRemoteAddr()));
    }

    // ---------------- 删除工单 ----------------

    @GetMapping("/deletions")
    @AdminPermission(AdminPermissions.REQUEST_READ)
    public ApiResponse<DeletionPageVO> listDeletions(
            @RequestParam(value = "status", required = false) String status,
            @RequestParam(value = "cursor", required = false) String cursor,
            @RequestParam(value = "limit", required = false) Integer limit) {
        return ApiResponse.ok(adminDataRequestService.listDeletions(status, cursor, limit));
    }

    @GetMapping("/deletions/{id}")
    @AdminPermission(AdminPermissions.REQUEST_READ)
    public ApiResponse<DeletionRequestVO> deletionDetail(@PathVariable("id") long id) {
        return ApiResponse.ok(adminDataRequestService.deletionDetail(id));
    }

    @PostMapping("/deletions/{id}/approve")
    @AdminPermission(AdminPermissions.REQUEST_PROCESS)
    public ApiResponse<DeletionRequestVO> approveDeletion(@PathVariable("id") long id,
            HttpServletRequest httpRequest) {
        return ApiResponse.ok(adminDataRequestService.approveDeletion(id, httpRequest.getRemoteAddr()));
    }

    @PostMapping("/deletions/{id}/cancel")
    @AdminPermission(AdminPermissions.REQUEST_PROCESS)
    public ApiResponse<DeletionRequestVO> cancelDeletion(@PathVariable("id") long id,
            HttpServletRequest httpRequest) {
        return ApiResponse.ok(adminDataRequestService.cancelDeletion(id, httpRequest.getRemoteAddr()));
    }
}