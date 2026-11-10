package com.offerdesk.module.user.application.controller;

import com.offerdesk.common.api.ApiResponse;
import com.offerdesk.module.user.application.domain.vo.ApplicationDetailResponse;
import com.offerdesk.module.user.application.domain.vo.ApplicationEventListResponse;
import com.offerdesk.module.user.application.domain.vo.ApplicationListResponse;
import com.offerdesk.module.user.application.domain.dto.ApplicationRevertRequest;
import com.offerdesk.module.user.application.domain.dto.ApplicationStatusUpdateRequest;
import com.offerdesk.module.user.application.domain.dto.ApplicationWithdrawRequest;
import com.offerdesk.module.user.application.domain.vo.ApplicationStatusUpdateResponse;
import com.offerdesk.module.user.application.domain.vo.ApplicationSummary;
import com.offerdesk.module.user.application.domain.dto.CreateApplicationRequest;
import com.offerdesk.module.user.application.service.ApplicationService;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
/**
 * 投递台账接口：创建投递、列表、详情、事件流与状态推进。
 */
@RestController
@RequestMapping("/api/v1/applications")
@SecurityRequirement(name = "bearerAuth")
public class ApplicationController {

    private final ApplicationService applicationService;

    public ApplicationController(ApplicationService applicationService) {
        this.applicationService = applicationService;
    }

    @PostMapping
    public ApiResponse<ApplicationSummary> create(@Valid @RequestBody CreateApplicationRequest request) {
        return ApiResponse.ok(applicationService.create(request));
    }

    @GetMapping
    public ApiResponse<ApplicationListResponse> list(
            @RequestParam(name = "status", required = false) String status,
            @RequestParam(name = "job_family", required = false) String jobFamily,
            @RequestParam(name = "overdue", required = false) Boolean overdue,
            @RequestParam(name = "applied_after", required = false) String appliedAfter,
            @RequestParam(name = "q", required = false) String q,
            @RequestParam(name = "limit", required = false) Integer limit,
            @RequestParam(name = "cursor", required = false) String cursor) {
        return ApiResponse.ok(applicationService.list(status, jobFamily, overdue, appliedAfter, q,
                limit, cursor));
    }

    @GetMapping("/{id}")
    public ApiResponse<ApplicationDetailResponse> detail(@PathVariable("id") long id) {
        return ApiResponse.ok(applicationService.detail(id));
    }

    @GetMapping("/{id}/events")
    public ApiResponse<ApplicationEventListResponse> events(@PathVariable("id") long id) {
        return ApiResponse.ok(applicationService.events(id));
    }

    @PatchMapping("/{id}/status")
    public ApiResponse<ApplicationStatusUpdateResponse> updateStatus(@PathVariable("id") long id,
            @Valid @RequestBody ApplicationStatusUpdateRequest request) {
        return ApiResponse.ok(applicationService.updateStatus(id, request));
    }

    @PostMapping("/{id}/withdraw")
    public ApiResponse<ApplicationStatusUpdateResponse> withdraw(@PathVariable("id") long id,
            @Valid @RequestBody ApplicationWithdrawRequest request) {
        return ApiResponse.ok(applicationService.withdraw(id, request));
    }

    /** 撤销最近一次状态推进（10 分钟内）。 */
    @PostMapping("/{id}/revert")
    public ApiResponse<ApplicationStatusUpdateResponse> revert(@PathVariable("id") long id,
            @Valid @RequestBody ApplicationRevertRequest request) {
        return ApiResponse.ok(applicationService.revert(id, request));
    }
}
