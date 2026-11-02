package com.offerdesk.user.controller;

import com.offerdesk.common.api.ApiResponse;
import com.offerdesk.user.service.CareerCatalogService;
import com.offerdesk.user.vo.CareerDirectionCapabilitiesVO;
import com.offerdesk.user.vo.CareerDirectionTreeVO;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 用户端职业方向目录与方向级常见能力。 */
@RestController
@RequestMapping("/api/v1/career")
public class CareerController {

    private final CareerCatalogService careerCatalogService;

    public CareerController(CareerCatalogService careerCatalogService) {
        this.careerCatalogService = careerCatalogService;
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
}
