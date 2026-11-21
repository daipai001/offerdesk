package com.offerdesk.module.user.career.service;

import com.offerdesk.module.user.career.domain.dto.CareerEventRequest;
import java.time.LocalDateTime;

public interface CareerEventService {

    void track(CareerEventRequest request);

    /** 按保留策略清理过期职业事件，供管理端保留任务调用。 */
    int purgeOlderThan(LocalDateTime cutoff, int batchSize);
}
