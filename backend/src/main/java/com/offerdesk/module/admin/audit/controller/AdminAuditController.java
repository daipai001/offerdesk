package com.offerdesk.module.admin.audit.controller;

import com.offerdesk.module.admin.auth.security.AdminPermission;
import com.offerdesk.module.admin.audit.service.AdminAuditQueryService;
import com.offerdesk.module.admin.audit.domain.vo.AuditLogPageVO;
import com.offerdesk.module.admin.audit.domain.vo.AuditLogVO;
import com.offerdesk.common.api.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import com.offerdesk.module.admin.audit.domain.vo.CsvFile;

import com.offerdesk.module.admin.auth.security.AdminPermissions;
/**
 * 管理端审计日志接口（契约 tag: admin-audit）。
 *
 * <p>全部只读；导出 CSV 需要单独的 audit.export 权限，且导出动作本身会写一条
 * AUDIT_EXPORT 审计 —— 「谁把审计导走了」必须可追。
 * /export 是字面量路径，Spring 会优先于 /{id} 匹配。
 */
@RestController
@RequestMapping("/admin/audit")
public class AdminAuditController {

    private final AdminAuditQueryService adminAuditQueryService;

    public AdminAuditController(AdminAuditQueryService adminAuditQueryService) {
        this.adminAuditQueryService = adminAuditQueryService;
    }

    @GetMapping
    @AdminPermission(AdminPermissions.AUDIT_READ)
    public ApiResponse<AuditLogPageVO> list(
            @RequestParam(value = "q", required = false) String q,
            @RequestParam(value = "action", required = false) String action,
            @RequestParam(value = "result", required = false) String result,
            @RequestParam(value = "from", required = false) String from,
            @RequestParam(value = "to", required = false) String to,
            @RequestParam(value = "cursor", required = false) String cursor,
            @RequestParam(value = "limit", required = false) Integer limit,
            @RequestParam(value = "offset", required = false) Integer offset) {
        return ApiResponse.ok(adminAuditQueryService.list(q, action, result, from, to, cursor, limit, offset));
    }

    @GetMapping("/{id}")
    @AdminPermission(AdminPermissions.AUDIT_READ)
    public ApiResponse<AuditLogVO> detail(@PathVariable("id") long id) {
        return ApiResponse.ok(adminAuditQueryService.detail(id));
    }

    /** CSV 直接返回文件流，不套 {code,message,data} 外壳（契约声明 text/csv）。 */
    @GetMapping("/export")
    @AdminPermission(AdminPermissions.AUDIT_EXPORT)
    public ResponseEntity<byte[]> export(
            @RequestParam(value = "q", required = false) String q,
            @RequestParam(value = "action", required = false) String action,
            @RequestParam(value = "result", required = false) String result,
            @RequestParam(value = "from", required = false) String from,
            @RequestParam(value = "to", required = false) String to,
            HttpServletRequest httpRequest) {
        CsvFile file = adminAuditQueryService.exportCsv(q, action, result, from, to,
                httpRequest.getRemoteAddr());
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + file.fileName() + "\"")
                .contentType(MediaType.parseMediaType("text/csv;charset=UTF-8"))
                .body(file.content());
    }
}