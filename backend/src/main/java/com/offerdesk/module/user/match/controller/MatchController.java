package com.offerdesk.module.user.match.controller;

import com.offerdesk.common.api.ApiResponse;
import com.offerdesk.module.user.match.domain.dto.MatchItemJudgementRequest;
import com.offerdesk.module.user.match.domain.dto.MatchRequest;
import com.offerdesk.module.user.match.service.AiAnalysisService;
import com.offerdesk.module.user.match.service.MatchService;
import com.offerdesk.module.user.match.domain.vo.AiAnalysisVO;
import com.offerdesk.module.user.match.domain.vo.MatchReportListResponse;
import com.offerdesk.module.user.match.domain.vo.MatchReportVO;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 匹配报告接口：生成报告、读取报告、人工修正判定、查看岗位历史报告、生成 AI 解读。
 */
@RestController
@RequestMapping("/api/v1")
@SecurityRequirement(name = "bearerAuth")
public class MatchController {

    private final MatchService matchService;
    private final AiAnalysisService aiAnalysisService;

    public MatchController(MatchService matchService, AiAnalysisService aiAnalysisService) {
        this.matchService = matchService;
        this.aiAnalysisService = aiAnalysisService;
    }

    @PostMapping("/jobs/{id}/match")
    public ApiResponse<MatchReportVO> generate(@PathVariable("id") long id,
            @RequestBody(required = false) MatchRequest request) {
        return ApiResponse.ok(matchService.generate(id, request));
    }

    @GetMapping("/reports/{id}")
    public ApiResponse<MatchReportVO> report(@PathVariable("id") long id) {
        return ApiResponse.ok(matchService.get(id));
    }

    /** 人工修正单条要求的判定，并立即重算覆盖度与分数。 */
    @PatchMapping("/reports/{id}/items/{requirementId}")
    public ApiResponse<MatchReportVO> updateJudgement(@PathVariable("id") long id,
            @PathVariable("requirementId") String requirementId,
            @Valid @RequestBody MatchItemJudgementRequest request) {
        return ApiResponse.ok(matchService.updateJudgement(id, requirementId, request));
    }

    @GetMapping("/jobs/{id}/reports")
    public ApiResponse<MatchReportListResponse> history(@PathVariable("id") long id) {
        return ApiResponse.ok(matchService.listByJob(id));
    }

    /** 读取已生成的 AI 解读；未生成时 data 为 null。 */
    @GetMapping("/reports/{id}/ai-analysis")
    public ApiResponse<AiAnalysisVO> aiAnalysis(@PathVariable("id") long id) {
        return ApiResponse.ok(aiAnalysisService.get(id));
    }

    /** 生成或刷新 AI 解读；只解释报告和建议，不修改报告分数。 */
    @PostMapping("/reports/{id}/ai-analysis")
    public ApiResponse<AiAnalysisVO> generateAiAnalysis(@PathVariable("id") long id) {
        return ApiResponse.ok(aiAnalysisService.generate(id));
    }
}
