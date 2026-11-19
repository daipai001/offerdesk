package com.offerdesk.module.admin.parses.controller;

import com.offerdesk.module.admin.auth.security.AdminPermission;
import com.offerdesk.module.admin.parses.service.AdminParseService;
import com.offerdesk.module.admin.parses.domain.vo.ParseTaskDetailVO;
import com.offerdesk.module.admin.parses.domain.vo.ParseTaskPageVO;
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
 * 管理端解析任务接口（契约 tag: admin-parses）。
 *
 * <p>读要 parse.read；重试要 parse.retry；切规则模式要 parse.rule。
 * 详情只返回脱敏摘要（≤120 字），不返回 JD 全文。
 */
@RestController
@RequestMapping("/admin/parses")
public class AdminParseController {

    private final AdminParseService adminParseService;

    public AdminParseController(AdminParseService adminParseService) {
        this.adminParseService = adminParseService;
    }

    @GetMapping
    @AdminPermission(AdminPermissions.PARSE_READ)
    public ApiResponse<ParseTaskPageVO> list(
            @RequestParam(value = "q", required = false) String q,
            @RequestParam(value = "user_id", required = false) Long userId,
            @RequestParam(value = "status", required = false) String status,
            @RequestParam(value = "engine", required = false) String engine,
            @RequestParam(value = "cursor", required = false) String cursor,
            @RequestParam(value = "limit", required = false) Integer limit,
            @RequestParam(value = "offset", required = false) Integer offset) {
        return ApiResponse.ok(adminParseService.list(q, userId, status, engine, cursor, limit, offset));
    }

    @GetMapping("/{id}")
    @AdminPermission(AdminPermissions.PARSE_READ)
    public ApiResponse<ParseTaskDetailVO> detail(@PathVariable("id") long id) {
        return ApiResponse.ok(adminParseService.detail(id));
    }

    @PostMapping("/{id}/retry")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @AdminPermission(AdminPermissions.PARSE_RETRY)
    public ApiResponse<ParseTaskDetailVO> retry(@PathVariable("id") long id,
            HttpServletRequest httpRequest) {
        return ApiResponse.ok(adminParseService.retry(id, httpRequest.getRemoteAddr()));
    }

    @PostMapping("/{id}/rule-mode")
    @AdminPermission(AdminPermissions.PARSE_RULE)
    public ApiResponse<ParseTaskDetailVO> ruleMode(@PathVariable("id") long id,
            HttpServletRequest httpRequest) {
        return ApiResponse.ok(adminParseService.ruleMode(id, httpRequest.getRemoteAddr()));
    }
}