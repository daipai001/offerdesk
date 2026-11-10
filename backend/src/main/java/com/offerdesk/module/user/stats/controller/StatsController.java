package com.offerdesk.module.user.stats.controller;

import com.offerdesk.common.api.ApiResponse;
import com.offerdesk.module.user.stats.service.StatsService;
import com.offerdesk.module.user.stats.domain.vo.StatsOverviewResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 看板接口：一次请求返回计数、漏斗和渠道分布。
 */
@RestController
@RequestMapping("/api/v1/stats")
public class StatsController {

    private final StatsService statsService;

    public StatsController(StatsService statsService) {
        this.statsService = statsService;
    }

    @GetMapping("/overview")
    public ApiResponse<StatsOverviewResponse> overview() {
        return ApiResponse.ok(statsService.overview());
    }
}
