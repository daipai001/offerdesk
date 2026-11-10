package com.offerdesk.module.user.career.service;

import com.offerdesk.module.user.career.domain.vo.CareerRecommendationVO;

public interface CareerDirectionMatchService {

    CareerRecommendationVO recommend();
    CareerRecommendationVO recommend(long userId);
}
