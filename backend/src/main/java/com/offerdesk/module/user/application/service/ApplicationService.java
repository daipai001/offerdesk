package com.offerdesk.module.user.application.service;

import com.offerdesk.module.user.application.domain.dto.ApplicationRevertRequest;
import com.offerdesk.module.user.application.domain.dto.ApplicationStatusUpdateRequest;
import com.offerdesk.module.user.application.domain.dto.ApplicationWithdrawRequest;
import com.offerdesk.module.user.application.domain.dto.CreateApplicationRequest;
import com.offerdesk.module.user.application.domain.vo.ApplicationDetailResponse;
import com.offerdesk.module.user.application.domain.vo.ApplicationEventListResponse;
import com.offerdesk.module.user.application.domain.vo.ApplicationListResponse;
import com.offerdesk.module.user.application.domain.vo.ApplicationStatusUpdateResponse;
import com.offerdesk.module.user.application.domain.vo.ApplicationSummary;

public interface ApplicationService {

    ApplicationListResponse list(String status, String jobFamily, Boolean overdue, String appliedAfter, String q, Integer limit, String cursor);
    ApplicationSummary create(CreateApplicationRequest request);
    ApplicationDetailResponse detail(long id);
    ApplicationEventListResponse events(long id);
    ApplicationStatusUpdateResponse updateStatus(long id, ApplicationStatusUpdateRequest request);
    ApplicationStatusUpdateResponse revert(long id, ApplicationRevertRequest request);
    ApplicationStatusUpdateResponse withdraw(long id, ApplicationWithdrawRequest request);
    void withdrawForJob(long jobId, String reason, String note);
    String statusForJob(long userId, long jobId);
    boolean reopenForJob(long jobId, String note);
}
