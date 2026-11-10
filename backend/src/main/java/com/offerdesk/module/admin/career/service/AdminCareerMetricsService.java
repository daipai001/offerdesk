package com.offerdesk.module.admin.career.service;

import com.offerdesk.module.admin.career.domain.vo.CareerMetricsVO;

public interface AdminCareerMetricsService {

    CareerMetricsVO metrics(Integer days);
}
