package com.offerdesk.module.user.application.controller;

import com.offerdesk.common.api.ApiResponse;
import com.offerdesk.module.user.application.domain.dto.ReviewCreateRequest;
import com.offerdesk.module.user.application.domain.dto.ReviewUpdateRequest;
import com.offerdesk.module.user.application.service.ReviewService;
import com.offerdesk.module.user.application.domain.vo.ReviewListResponse;
import com.offerdesk.module.user.application.domain.vo.ReviewVO;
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
 * 复盘接口：追加复盘原文并查看历史复盘。
 */
@RestController
@RequestMapping("/api/v1")
@SecurityRequirement(name = "bearerAuth")
public class ReviewController {

    private final ReviewService reviewService;

    public ReviewController(ReviewService reviewService) {
        this.reviewService = reviewService;
    }

    @PostMapping("/applications/{id}/reviews")
    public ApiResponse<ReviewVO> create(@PathVariable("id") long id,
            @Valid @RequestBody ReviewCreateRequest request) {
        return ApiResponse.ok(reviewService.create(id, request));
    }

    @PatchMapping("/reviews/{id}")
    public ApiResponse<ReviewVO> update(@PathVariable("id") long id,
            @Valid @RequestBody ReviewUpdateRequest request) {
        return ApiResponse.ok(reviewService.update(id, request));
    }

    @DeleteMapping("/reviews/{id}")
    public ApiResponse<Void> delete(@PathVariable("id") long id) {
        reviewService.delete(id);
        return ApiResponse.ok();
    }

    @GetMapping("/applications/{id}/reviews")
    public ApiResponse<ReviewListResponse> list(@PathVariable("id") long id) {
        return ApiResponse.ok(reviewService.list(id));
    }
}
