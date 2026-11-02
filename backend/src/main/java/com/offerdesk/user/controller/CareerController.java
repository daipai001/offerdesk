package com.offerdesk.user.controller;

import com.offerdesk.common.api.ApiResponse;
import com.offerdesk.user.service.CareerCatalogService;
import com.offerdesk.user.service.CareerDirectionMatchService;
import com.offerdesk.user.service.CareerJobPickerService;
import com.offerdesk.user.service.UserCapabilityProfileService;
import com.offerdesk.user.vo.CareerDirectionCapabilitiesVO;
import com.offerdesk.user.vo.CareerDirectionTreeVO;
import com.offerdesk.user.vo.CareerJobOptionsVO;
import com.offerdesk.user.vo.CareerRecommendationVO;
import com.offerdesk.user.vo.UserCapabilityProfileVO;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 用户端职业方向目录、方向级常见能力与三级岗位选择器。 */
@RestController
@RequestMapping("/api/v1/career")
public class CareerController {

    private final CareerCatalogService careerCatalogService;
    private final CareerJobPickerService careerJobPickerService;
    private final UserCapabilityProfileService userCapabilityProfileService;
    private final CareerDirectionMatchService careerDirectionMatchService;

    public CareerController(CareerCatalogService careerCatalogService,
            CareerJobPickerService careerJobPickerService,
            UserCapabilityProfileService userCapabilityProfileService,
            CareerDirectionMatchService careerDirectionMatchService) {
        this.careerCatalogService = careerCatalogService;
        this.careerJobPickerService = careerJobPickerService;
        this.userCapabilityProfileService = userCapabilityProfileService;
        this.careerDirectionMatchService = careerDirectionMatchService;
    }

    @GetMapping("/profile")
    public ApiResponse<UserCapabilityProfileVO> profile() {
        return ApiResponse.ok(userCapabilityProfileService.profile());
    }

    @GetMapping("/recommendations")
    public ApiResponse<CareerRecommendationVO> recommendations() {
        return ApiResponse.ok(careerDirectionMatchService.recommend());
    }

    @GetMapping("/directions")
    public ApiResponse<CareerDirectionTreeVO> directions() {
        return ApiResponse.ok(careerCatalogService.tree());
    }

    @GetMapping("/directions/{code}/capabilities")
    public ApiResponse<CareerDirectionCapabilitiesVO> capabilities(
            @PathVariable("code") String code,
            @RequestParam(value = "cluster_id", required = false) Long clusterId) {
        return ApiResponse.ok(careerCatalogService.capabilities(code, clusterId));
    }

    @GetMapping("/job-options")
    public ApiResponse<CareerJobOptionsVO> jobOptions(
            @RequestParam(value = "family", required = false) String family,
            @RequestParam(value = "direction", required = false) String direction,
            @RequestParam(value = "q", required = false) String q) {
        return ApiResponse.ok(careerJobPickerService.options(family, direction, q));
    }
}
