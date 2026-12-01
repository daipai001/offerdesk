package com.offerdesk.module.user.application.controller;

import com.offerdesk.common.api.ApiResponse;
import com.offerdesk.module.user.application.domain.dto.InterviewCreateRequest;
import com.offerdesk.module.user.application.domain.dto.InterviewUpdateRequest;
import com.offerdesk.module.user.application.service.InterviewService;
import com.offerdesk.module.user.application.domain.vo.InterviewListResponse;
import com.offerdesk.module.user.application.domain.vo.InterviewVO;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 面试接口：创建计划、更新完成状态、查看面试列表。
 */
@RestController
@RequestMapping("/api/v1")
@SecurityRequirement(name = "bearerAuth")
public class InterviewController {

    private final InterviewService interviewService;

    public InterviewController(InterviewService interviewService) {
        this.interviewService = interviewService;
    }

    @PostMapping("/applications/{id}/interviews")
    public ApiResponse<InterviewVO> create(@PathVariable("id") long id,
            @Valid @RequestBody InterviewCreateRequest request) {
        return ApiResponse.ok(interviewService.create(id, request));
    }

    @GetMapping("/applications/{id}/interviews")
    public ApiResponse<InterviewListResponse> list(@PathVariable("id") long id) {
        return ApiResponse.ok(interviewService.list(id));
    }

    @PatchMapping("/interviews/{id}")
    public ApiResponse<InterviewVO> update(@PathVariable("id") long id,
            @Valid @RequestBody InterviewUpdateRequest request) {
        return ApiResponse.ok(interviewService.update(id, request));
    }

    @DeleteMapping("/interviews/{id}")
    public ApiResponse<Void> delete(@PathVariable("id") long id) {
        interviewService.delete(id);
        return ApiResponse.ok();
    }
}
