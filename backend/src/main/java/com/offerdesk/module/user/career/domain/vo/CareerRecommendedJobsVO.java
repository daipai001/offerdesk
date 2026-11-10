package com.offerdesk.module.user.career.domain.vo;

import java.util.List;

/** 某个方向下、带推荐动作的用户岗位列表。 */
public record CareerRecommendedJobsVO(String directionCode, String directionName,
        List<CareerJobOptionVO> jobs) {
}
