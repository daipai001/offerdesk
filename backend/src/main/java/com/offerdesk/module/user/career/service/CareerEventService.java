package com.offerdesk.module.user.career.service;

import com.offerdesk.module.user.career.domain.dto.CareerEventRequest;

public interface CareerEventService {

    void track(CareerEventRequest request);
}
