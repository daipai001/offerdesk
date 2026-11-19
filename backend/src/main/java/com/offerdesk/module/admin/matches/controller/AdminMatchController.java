package com.offerdesk.module.admin.matches.controller;

import com.offerdesk.module.admin.matches.domain.dto.MatchReviewRequest;
import com.offerdesk.module.admin.auth.security.AdminPermission;
import com.offerdesk.module.admin.matches.service.AdminMatchService;
import com.offerdesk.module.admin.matches.domain.vo.MatchReportDetailVO;
import com.offerdesk.module.admin.matches.domain.vo.MatchReportPageVO;
import com.offerdesk.module.admin.matches.domain.vo.MatchReportVO;
import com.offerdesk.common.api.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.offerdesk.module.admin.auth.security.AdminPermissions;
/**
 * 管理端匹配质量接口（契约 tag: admin-matches）。
 *
 * <p>读要 match.read；复核/标记要 match.review。详情不返回 items/gaps/input_snapshot，
 * 只有分数、覆盖、门槛、证据条数、复核备注与复核历史。
 */
@RestController
@RequestMapping("/admin/matches")
public class AdminMatchController {

    private final AdminMatchService adminMatchService;

    public AdminMatchController(AdminMatchService adminMatchService) {
        this.adminMatchService = adminMatchService;
    }

    @GetMapping
    @AdminPermission(AdminPermissions.MATCH_READ)
    public ApiResponse<MatchReportPageVO> list(
            @RequestParam(value = "q", required = false) String q,
            @RequestParam(value = "user_id", required = false) Long userId,
            @RequestParam(value = "review_status", required = false) String reviewStatus,
            @RequestParam(value = "min_score", required = false) Integer minScore,
            @RequestParam(value = "cursor", required = false) String cursor,
            @RequestParam(value = "limit", required = false) Integer limit,
            @RequestParam(value = "offset", required = false) Integer offset) {
        return ApiResponse.ok(adminMatchService.list(q, userId, reviewStatus, minScore, cursor, limit, offset));
    }

    @GetMapping("/{id}")
    @AdminPermission(AdminPermissions.MATCH_READ)
    public ApiResponse<MatchReportDetailVO> detail(@PathVariable("id") long id) {
        return ApiResponse.ok(adminMatchService.detail(id));
    }

    @PatchMapping("/{id}/review")
    @AdminPermission(AdminPermissions.MATCH_REVIEW)
    public ApiResponse<MatchReportVO> review(@PathVariable("id") long id,
            @Valid @RequestBody MatchReviewRequest request, HttpServletRequest httpRequest) {
        return ApiResponse.ok(adminMatchService.review(id, request.reviewStatus(), request.note(),
                httpRequest.getRemoteAddr()));
    }
}