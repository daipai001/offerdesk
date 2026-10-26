package com.offerdesk.controller;

import com.offerdesk.common.api.ApiResponse;
import com.offerdesk.dto.ResumeImportConfirmRequest;
import com.offerdesk.dto.ResumeItemBatchDeleteRequest;
import com.offerdesk.dto.ResumeItemCreateRequest;
import com.offerdesk.dto.ResumeItemUpdateRequest;
import com.offerdesk.dto.ResumeOptimizationAcceptRequest;
import com.offerdesk.dto.ResumeOptimizationRequest;
import com.offerdesk.service.ResumeImportService;
import com.offerdesk.service.ResumeOptimizationService;
import com.offerdesk.service.ResumeService;
import com.offerdesk.vo.ResumeBatchDeleteResponse;
import com.offerdesk.vo.ResumeDeleteResponse;
import com.offerdesk.vo.ResumeImportConfirmResponse;
import com.offerdesk.vo.ResumeImportVO;
import com.offerdesk.vo.ResumeItemMutationResponse;
import com.offerdesk.vo.ResumeOptimizationVO;
import com.offerdesk.vo.ResumeResponse;
import com.offerdesk.vo.ResumeVersionVO;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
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
 * 能力库接口：能力条目 CRUD、简历版本查询、文件导入与岗位定制优化。
 */
@RestController
@RequestMapping("/api/v1/resume")
public class ResumeController {

    private final ResumeService resumeService;
    private final ResumeImportService resumeImportService;
    private final ResumeOptimizationService optimizationService;

    public ResumeController(ResumeService resumeService, ResumeImportService resumeImportService,
            ResumeOptimizationService optimizationService) {
        this.resumeService = resumeService;
        this.resumeImportService = resumeImportService;
        this.optimizationService = optimizationService;
    }

    @GetMapping
    public ApiResponse<ResumeResponse> overview() {
        return ApiResponse.ok(resumeService.overview());
    }

    /** 上传简历文件，返回候选能力条目，等待用户确认。 */
    @PostMapping("/imports")
    public ApiResponse<ResumeImportVO> upload(@RequestParam("file") MultipartFile file) {
        return ApiResponse.ok(resumeImportService.upload(file));
    }

    @GetMapping("/imports/{id}")
    public ApiResponse<ResumeImportVO> importDetail(@PathVariable("id") long id) {
        return ApiResponse.ok(resumeImportService.detail(id));
    }

    /** 确认导入选中的候选条目，并生成新的简历版本。 */
    @PostMapping("/imports/{id}/confirm")
    public ApiResponse<ResumeImportConfirmResponse> confirmImport(@PathVariable("id") long id,
            @Valid @RequestBody ResumeImportConfirmRequest request) {
        return ApiResponse.ok(resumeImportService.confirm(id, request));
    }

    @PostMapping("/items")
    public ApiResponse<ResumeItemMutationResponse> create(@Valid @RequestBody ResumeItemCreateRequest request) {
        return ApiResponse.ok(resumeService.create(request));
    }

    @PatchMapping("/items/{id}")
    public ApiResponse<ResumeItemMutationResponse> update(@PathVariable("id") long id,
            @Valid @RequestBody ResumeItemUpdateRequest request) {
        return ApiResponse.ok(resumeService.update(id, request));
    }

    @DeleteMapping("/items/{id}")
    public ApiResponse<ResumeDeleteResponse> delete(@PathVariable("id") long id) {
        return ApiResponse.ok(resumeService.delete(id));
    }

    /** 批量软删能力条目，只生成一次新版本快照。 */
    @PostMapping("/items/batch-delete")
    public ApiResponse<ResumeBatchDeleteResponse> deleteBatch(
            @Valid @RequestBody ResumeItemBatchDeleteRequest request) {
        return ApiResponse.ok(resumeService.deleteBatch(request.ids()));
    }

    /** 针对岗位生成简历改写建议；只读现有证据，不编造经历。 */
    @PostMapping("/optimizations")
    public ApiResponse<ResumeOptimizationVO> createOptimization(
            @Valid @RequestBody ResumeOptimizationRequest request) {
        return ApiResponse.ok(optimizationService.create(request));
    }

    @GetMapping("/optimizations/{id}")
    public ApiResponse<ResumeOptimizationVO> optimization(@PathVariable("id") long id) {
        return ApiResponse.ok(optimizationService.get(id));
    }

    /** 接受选中建议，从来源版本生成一个独立的新版本。 */
    @PostMapping("/optimizations/{id}/accept")
    public ApiResponse<ResumeVersionVO> acceptOptimization(@PathVariable("id") long id,
            @Valid @RequestBody ResumeOptimizationAcceptRequest request) {
        return ApiResponse.ok(optimizationService.accept(id, request));
    }
}
