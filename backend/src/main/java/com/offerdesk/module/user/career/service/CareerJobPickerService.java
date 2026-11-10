package com.offerdesk.module.user.career.service;

import com.offerdesk.module.user.career.domain.vo.CareerJobOptionsVO;
import com.offerdesk.module.user.career.domain.vo.CareerRecommendedJobsVO;

public interface CareerJobPickerService {

    CareerJobOptionsVO options(String familyCode, String directionCode, String q);
    CareerRecommendedJobsVO recommended(String directionCode);
}
