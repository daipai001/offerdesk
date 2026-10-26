package com.offerdesk.controller;

import com.offerdesk.common.api.ApiResponse;
import com.offerdesk.common.paging.CursorPage;
import com.offerdesk.dto.CreateJobRequest;
import com.offerdesk.dto.JobAbandonRequest;
import com.offerdesk.dto.JobLinkImportRequest;
import com.offerdesk.dto.JobStashRequest;
import com.offerdesk.dto.JobUpdateRequest;
import com.offerdesk.dto.ParseJobRequest;
import com.offerdesk.dto.RequirementOpsRequest;
import com.offerdesk.service.JobImportService;
import com.offerdesk.service.JobService;
import com.offerdesk.vo.JobCreatedResponse;
import com.offerdesk.vo.JobDecisionResponse;
import com.offerdesk.vo.JobDetailVO;
import com.offerdesk.vo.JobSummary;
import com.offerdesk.vo.JobTextImportResponse;
import com.offerdesk.vo.JobUpdateResponse;
import com.offerdesk.vo.ParseStatusVO;
import com.offerdesk.vo.RequirementOpsResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
/**
 * 岗位接口：录入、详情、解析状态、字段修正、要求项维护与链接/截图导入。
 */
@RestController
@RequestMapping("/api/v1/jobs")
@SecurityRequirement(name = "bearerAuth")
public class JobController {

    private final JobService jobService;
    private final JobImportService jobImportService;

    public JobController(JobService jobService, JobImportService jobImportService) {
        this.jobService = jobService;
        this.jobImportService = jobImportService;
    }

    @PostMapping
    public ApiResponse<JobCreatedResponse> create(@Valid @RequestBody CreateJobRequest request) {
        return ApiResponse.ok(jobService.create(request));
    }

    /** 链接导入：只抓取公网页面正文，用户确认后再创建岗位。 */
    @PostMapping("/imports/link")
    public ApiResponse<JobTextImportResponse> importLink(
            @Valid @RequestBody JobLinkImportRequest request) {
        return ApiResponse.ok(jobImportService.importLink(request));
    }

    /** 截图 OCR 导入：需要配置视觉模型；返回识别文本供用户确认。 */
    @PostMapping(value = "/imports/image", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<JobTextImportResponse> importImage(
            @RequestParam("file") MultipartFile file) {
        return ApiResponse.ok(jobImportService.importImage(file));
    }

    @GetMapping
    public ApiResponse<CursorPage<JobSummary>> list(
            @RequestParam(name = "q", required = false) String q,
            @RequestParam(name = "parse_status", required = false) String parseStatus,
            @RequestParam(name = "decision", required = false) String decision,
            @RequestParam(name = "has_application", required = false) Boolean hasApplication,
            @RequestParam(name = "archived", required = false) Boolean archived,
            @RequestParam(name = "job_family", required = false) String jobFamily,
            @RequestParam(name = "limit", required = false) Integer limit,
            @RequestParam(name = "cursor", required = false) String cursor) {
        return ApiResponse.ok(jobService.list(q, parseStatus, decision, hasApplication, archived,
                jobFamily, limit, cursor));
    }

    @GetMapping("/{id}")
    public ApiResponse<JobDetailVO> detail(@PathVariable("id") long id) {
        return ApiResponse.ok(jobService.detail(id));
    }

    @PatchMapping("/{id}")
    public ApiResponse<JobUpdateResponse> update(@PathVariable("id") long id,
            @Valid @RequestBody JobUpdateRequest request) {
        return ApiResponse.ok(jobService.update(id, request));
    }

    @PostMapping("/{id}/parse")
    public ApiResponse<ParseStatusVO> parse(@PathVariable("id") long id,
            @RequestBody(required = false) ParseJobRequest request) {
        return ApiResponse.ok(jobService.parseJob(id, request));
    }

    @GetMapping("/{id}/parse")
    public ApiResponse<ParseStatusVO> parseStatus(@PathVariable("id") long id) {
        return ApiResponse.ok(jobService.parseStatus(id));
    }

    @PatchMapping("/{id}/requirements")
    public ApiResponse<RequirementOpsResponse> updateRequirements(@PathVariable("id") long id,
            @Valid @RequestBody RequirementOpsRequest request) {
        return ApiResponse.ok(jobService.updateRequirements(id, request));
    }

    /** 暂存岗位：新建岗位即暂存，这里用于补写暂存备注，重复调用幂等。 */
    @PostMapping("/{id}/stash")
    public ApiResponse<JobDecisionResponse> stash(@PathVariable("id") long id,
            @Valid @RequestBody(required = false) JobStashRequest request) {
        return ApiResponse.ok(jobService.stash(id, request));
    }

    @PostMapping("/{id}/abandon")
    public ApiResponse<JobDecisionResponse> abandon(@PathVariable("id") long id,
            @Valid @RequestBody JobAbandonRequest request) {
        return ApiResponse.ok(jobService.abandon(id, request));
    }
}
