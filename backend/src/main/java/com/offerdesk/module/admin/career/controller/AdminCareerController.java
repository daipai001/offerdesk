package com.offerdesk.module.admin.career.controller;

import com.offerdesk.module.admin.career.domain.dto.CareerAliasMergeRequest;
import com.offerdesk.module.admin.career.domain.dto.CareerClusterSplitRequest;
import com.offerdesk.module.admin.career.domain.dto.CareerClusterUpdateRequest;
import com.offerdesk.module.admin.career.domain.dto.CareerSampleUpdateRequest;
import com.offerdesk.module.admin.auth.security.AdminPermission;
import com.offerdesk.module.admin.career.service.AdminCareerService;
import com.offerdesk.module.admin.career.service.AdminCareerMetricsService;
import com.offerdesk.module.admin.career.service.AdminCareerTaskService;
import com.offerdesk.module.admin.career.domain.vo.CareerAliasVO;
import com.offerdesk.module.admin.career.domain.vo.CareerCapabilityOptionVO;
import com.offerdesk.module.admin.career.domain.vo.CareerClusterDetailVO;
import com.offerdesk.module.admin.career.domain.vo.CareerClusterPageVO;
import com.offerdesk.module.admin.career.domain.vo.CareerExtractionRebuildVO;
import com.offerdesk.module.admin.career.domain.vo.CareerMetricsVO;
import com.offerdesk.module.admin.career.domain.vo.CareerRebuildVO;
import com.offerdesk.module.admin.career.domain.vo.CareerTaskVO;
import com.offerdesk.common.api.ApiResponse;
import com.offerdesk.module.user.career.domain.vo.CareerDirectionTreeVO;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import com.offerdesk.common.api.BizException;
import com.offerdesk.common.api.ErrorCode;

import com.offerdesk.module.admin.auth.security.AdminPermissions;
/**
 * 管理端公共岗位能力库接口（契约 tag: admin-career）。
 * 只维护去标识化后的公共统计，不返回用户 ID、原始 JD 或个人备注。
 */
@RestController
@RequestMapping("/admin/career")
public class AdminCareerController {

    private final AdminCareerService adminCareerService;
    private final AdminCareerMetricsService adminCareerMetricsService;
    private final AdminCareerTaskService adminCareerTaskService;

    public AdminCareerController(AdminCareerService adminCareerService,
            AdminCareerMetricsService adminCareerMetricsService,
            AdminCareerTaskService adminCareerTaskService) {
        this.adminCareerService = adminCareerService;
        this.adminCareerMetricsService = adminCareerMetricsService;
        this.adminCareerTaskService = adminCareerTaskService;
    }

    @GetMapping("/directions")
    @AdminPermission(AdminPermissions.CAREER_READ)
    public ApiResponse<CareerDirectionTreeVO> directions() {
        return ApiResponse.ok(adminCareerService.directions());
    }

    @GetMapping("/capabilities")
    @AdminPermission(AdminPermissions.CAREER_READ)
    public ApiResponse<List<CareerCapabilityOptionVO>> capabilities() {
        return ApiResponse.ok(adminCareerService.capabilities());
    }

    @GetMapping("/metrics")
    @AdminPermission(AdminPermissions.CAREER_READ)
    public ApiResponse<CareerMetricsVO> metrics(
            @RequestParam(value = "days", required = false) Integer days) {
        return ApiResponse.ok(adminCareerMetricsService.metrics(days));
    }

    @PostMapping("/capability-aliases/merge")
    @AdminPermission(AdminPermissions.CAREER_MANAGE)
    public ApiResponse<CareerAliasVO> mergeAlias(@Valid @RequestBody CareerAliasMergeRequest request,
            HttpServletRequest httpRequest) {
        return ApiResponse.ok(adminCareerService.mergeAlias(request,
                httpRequest.getRemoteAddr()));
    }

    @GetMapping("/job-clusters")
    @AdminPermission(AdminPermissions.CAREER_READ)
    public ApiResponse<CareerClusterPageVO> clusters(
            @RequestParam(value = "q", required = false) String q,
            @RequestParam(value = "family", required = false) String family,
            @RequestParam(value = "direction", required = false) String direction,
            @RequestParam(value = "min_samples", required = false) Integer minSamples,
            @RequestParam(value = "unclassified", required = false) Boolean unclassified,
            @RequestParam(value = "limit", required = false) Integer limit,
            @RequestParam(value = "offset", required = false) Integer offset) {
        return ApiResponse.ok(adminCareerService.list(q, family, direction, minSamples,
                unclassified, limit, offset));
    }

    @GetMapping("/job-clusters/{id}")
    @AdminPermission(AdminPermissions.CAREER_READ)
    public ApiResponse<CareerClusterDetailVO> cluster(@PathVariable("id") long id) {
        return ApiResponse.ok(adminCareerService.detail(id));
    }

    @PatchMapping("/job-clusters/{id}")
    @AdminPermission(AdminPermissions.CAREER_MANAGE)
    public ApiResponse<CareerClusterDetailVO> updateCluster(@PathVariable("id") long id,
            @Valid @RequestBody CareerClusterUpdateRequest request,
            HttpServletRequest httpRequest) {
        return ApiResponse.ok(adminCareerService.updateCluster(id, request,
                httpRequest.getRemoteAddr()));
    }

    @PatchMapping("/samples/{id}")
    @AdminPermission(AdminPermissions.CAREER_MANAGE)
    public ApiResponse<CareerClusterDetailVO> updateSample(@PathVariable("id") long id,
            @Valid @RequestBody CareerSampleUpdateRequest request,
            HttpServletRequest httpRequest) {
        return ApiResponse.ok(adminCareerService.updateSample(id, request,
                httpRequest.getRemoteAddr()));
    }

    @PostMapping("/job-clusters/{sourceId}/merge-into/{targetId}")
    @AdminPermission(AdminPermissions.CAREER_MANAGE)
    public ApiResponse<CareerClusterDetailVO> mergeCluster(
            @PathVariable("sourceId") long sourceId,
            @PathVariable("targetId") long targetId,
            HttpServletRequest httpRequest) {
        return ApiResponse.ok(adminCareerService.mergeCluster(sourceId, targetId,
                httpRequest.getRemoteAddr()));
    }

    @PostMapping("/job-clusters/{id}/split")
    @AdminPermission(AdminPermissions.CAREER_MANAGE)
    public ApiResponse<CareerClusterDetailVO> splitCluster(@PathVariable("id") long id,
            @Valid @RequestBody CareerClusterSplitRequest request,
            HttpServletRequest httpRequest) {
        return ApiResponse.ok(adminCareerService.splitCluster(id, request,
                httpRequest.getRemoteAddr()));
    }

    @PostMapping("/rebuild")
    @AdminPermission(AdminPermissions.CAREER_MANAGE)
    public ApiResponse<CareerRebuildVO> rebuild(HttpServletRequest httpRequest) {
        return ApiResponse.ok(adminCareerService.rebuild(httpRequest.getRemoteAddr()));
    }

    @PostMapping("/extractions/rebuild")
    @AdminPermission(AdminPermissions.CAREER_MANAGE)
    public ApiResponse<CareerExtractionRebuildVO> rebuildExtractions(
            HttpServletRequest httpRequest) {
        return ApiResponse.ok(adminCareerService.rebuildExtractions(httpRequest.getRemoteAddr()));
    }

    @PostMapping("/rebuild-async")
    @AdminPermission(AdminPermissions.CAREER_MANAGE)
    public ApiResponse<CareerTaskVO> rebuildAsync(HttpServletRequest httpRequest) {
        return ApiResponse.ok(adminCareerTaskService.startMarketRebuild(httpRequest.getRemoteAddr()));
    }

    @PostMapping("/extractions/rebuild-async")
    @AdminPermission(AdminPermissions.CAREER_MANAGE)
    public ApiResponse<CareerTaskVO> rebuildExtractionsAsync(HttpServletRequest httpRequest) {
        return ApiResponse.ok(adminCareerTaskService.startExtractionRebuild(httpRequest.getRemoteAddr()));
    }

    @GetMapping("/tasks/{id}")
    @AdminPermission(AdminPermissions.CAREER_MANAGE)
    public ApiResponse<CareerTaskVO> task(@PathVariable("id") String id) {
        CareerTaskVO task = adminCareerTaskService.status(id);
        if (task == null) {
            throw new com.offerdesk.common.api.BizException(
                    com.offerdesk.common.api.ErrorCode.NOT_FOUND, "任务不存在或已过期");
        }
        return ApiResponse.ok(task);
    }
}
