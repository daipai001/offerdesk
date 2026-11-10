package com.offerdesk.module.user.career.service;

import com.offerdesk.module.user.career.domain.vo.CareerDirectionCapabilitiesVO;
import com.offerdesk.module.user.career.domain.vo.CareerDirectionTreeVO;

public interface CareerCatalogService {

    CareerDirectionTreeVO tree();
    CareerDirectionCapabilitiesVO capabilities(String code, Long clusterId);
}
