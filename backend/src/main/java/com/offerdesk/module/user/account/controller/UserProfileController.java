package com.offerdesk.module.user.account.controller;

import com.offerdesk.common.api.ApiResponse;
import com.offerdesk.module.user.account.domain.dto.UserProfileUpdateRequest;
import com.offerdesk.module.user.account.service.UserProfileService;
import com.offerdesk.module.user.account.domain.vo.UserProfileVO;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 用户画像接口：结构化画像、技能聚合与统计。
 */
@RestController
@RequestMapping("/api/v1/me/user-profile")
@SecurityRequirement(name = "bearerAuth")
public class UserProfileController {

    private final UserProfileService profileService;

    public UserProfileController(UserProfileService profileService) {
        this.profileService = profileService;
    }

    @GetMapping
    public ApiResponse<UserProfileVO> get() {
        return ApiResponse.ok(profileService.get());
    }

    @PatchMapping
    public ApiResponse<UserProfileVO> update(@Valid @RequestBody UserProfileUpdateRequest request) {
        return ApiResponse.ok(profileService.update(request));
    }
}
