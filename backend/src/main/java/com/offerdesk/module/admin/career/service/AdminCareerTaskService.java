package com.offerdesk.module.admin.career.service;

import com.offerdesk.module.admin.career.domain.vo.CareerTaskVO;

public interface AdminCareerTaskService {

    void recoverInterruptedTasks();
    CareerTaskVO startMarketRebuild(String ip);
    CareerTaskVO startExtractionRebuild(String ip);
    CareerTaskVO status(String id);
}
