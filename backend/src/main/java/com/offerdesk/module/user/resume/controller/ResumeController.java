package com.offerdesk.module.user.resume.controller;

import com.offerdesk.common.api.ApiResponse;
import com.offerdesk.module.user.resume.domain.dto.ResumeCreateRequest;
import com.offerdesk.module.user.resume.domain.dto.ResumeImportConfirmRequest;
import com.offerdesk.module.user.resume.domain.dto.ResumeItemBatchDeleteRequest;
import com.offerdesk.module.user.resume.domain.dto.ResumeItemCreateRequest;
import com.offerdesk.module.user.resume.domain.dto.ResumeItemUpdateRequest;
import com.offerdesk.module.user.resume.domain.dto.ResumeOptimizationAcceptRequest;
import com.offerdesk.module.user.resume.domain.dto.ResumeOptimizationRequest;
import com.offerdesk.module.user.resume.domain.dto.ResumeRenameRequest;
import com.offerdesk.module.user.resume.service.ResumeImportService;
import com.offerdesk.module.user.resume.service.ResumeOptimizationService;
import com.offerdesk.module.user.resume.service.ResumeService;
import com.offerdesk.module.user.resume.domain.vo.ResumeBatchDeleteResponse;
import com.offerdesk.module.user.resume.domain.vo.ResumeDeleteResponse;
import com.offerdesk.module.user.resume.domain.vo.ResumeImportConfirmResponse;
import com.offerdesk.module.user.resume.domain.vo.ResumeImportVO;
import com.offerdesk.module.user.resume.domain.vo.ResumeItemMutationResponse;
import com.offerdesk.module.user.resume.domain.vo.ResumeOptimizationVO;
import com.offerdesk.module.user.resume.domain.vo.ResumeResponse;
import com.offerdesk.module.user.resume.domain.vo.ResumeSummaryVO;
import com.offerdesk.module.user.resume.domain.vo.ResumeVersionDetailVO;
import com.offerdesk.module.user.resume.domain.vo.ResumeVersionVO;
import io.swagger.v3.oas.annotations.Operation;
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

    /** 新建简历：最多 3 份，名称用户内唯一，新建后自动成为当前简历。 */
    @PostMapping("/resumes")
    public ApiResponse<ResumeSummaryVO> createResume(@Valid @RequestBody ResumeCreateRequest request) {
        return ApiResponse.ok(resumeService.createResume(request.name()));
    }

    /** 重命名简历。 */
    @PatchMapping("/resumes/{id}")
    public ApiResponse<ResumeSummaryVO> renameResume(@PathVariable("id") long id,
            @Valid @RequestBody ResumeRenameRequest request) {
        return ApiResponse.ok(resumeService.renameResume(id, request.name()));
    }

    /** 切换当前简历：之后的条目编辑和匹配都基于这份简历。 */
    @PostMapping("/resumes/{id}/switch")
    public ApiResponse<ResumeSummaryVO> switchResume(@PathVariable("id") long id) {
        return ApiResponse.ok(resumeService.switchResume(id));
    }

    @Operation(summary = "切换简历版本",
            description = "把指定版本的内容加载到当前能力库，并作为后续匹配/投递使用的版本。每份简历最多 3 个可见版本。")
    @PostMapping("/versions/{id}/switch")
    public ApiResponse<ResumeVersionVO> switchVersion(@PathVariable("id") long id) {
        return ApiResponse.ok(resumeService.switchVersion(id));
    }

    /** 旧接口兼容：行为与 POST /versions/{id}/switch 相同，新客户端不要再使用。 */
    @Deprecated
    @Operation(summary = "切换简历版本（旧接口）",
            description = "兼容旧客户端，行为与 POST /versions/{id}/switch 相同。新客户端请使用 /switch。")
    @PatchMapping("/versions/{id}/default")
    public ApiResponse<ResumeVersionVO> legacySwitchVersion(@PathVariable("id") long id) {
        return ApiResponse.ok(resumeService.switchVersion(id));
    }

    @Operation(summary = "新建简历版本", description = "复制当前能力库并设为当前版本；每份简历最多 3 个可见版本。")
    @PostMapping("/versions")
    public ApiResponse<ResumeVersionVO> createVersion() {
        return ApiResponse.ok(resumeService.createVersion());
    }

    @Operation(summary = "删除简历版本", description = "归档历史版本；当前展示的版本不能直接删除。历史报告仍保留。")
    @DeleteMapping("/versions/{id}")
    public ApiResponse<ResumeDeleteResponse> deleteVersion(@PathVariable("id") long id) {
        return ApiResponse.ok(resumeService.deleteVersion(id));
    }

    @Operation(summary = "查看简历版本内容", description = "返回版本快照中的完整能力条目；归档版本不可查看。")
    @GetMapping("/versions/{id}")
    public ApiResponse<ResumeVersionDetailVO> versionDetail(@PathVariable("id") long id) {
        return ApiResponse.ok(resumeService.versionDetail(id));
    }

    /** 删除简历：软删该简历及其条目，至少要保留一份。 */
    @DeleteMapping("/resumes/{id}")
    public ApiResponse<ResumeDeleteResponse> deleteResume(@PathVariable("id") long id) {
        return ApiResponse.ok(resumeService.deleteResume(id));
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
