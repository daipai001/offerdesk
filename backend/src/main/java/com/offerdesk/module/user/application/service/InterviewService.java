package com.offerdesk.module.user.application.service;

import com.offerdesk.module.user.application.domain.dto.InterviewCreateRequest;
import com.offerdesk.module.user.application.domain.dto.InterviewUpdateRequest;
import com.offerdesk.module.user.application.domain.vo.InterviewListResponse;
import com.offerdesk.module.user.application.domain.vo.InterviewVO;

public interface InterviewService {

    InterviewVO create(long applicationId, InterviewCreateRequest request);
    InterviewVO update(long interviewId, InterviewUpdateRequest request);
    void delete(long interviewId);
    InterviewListResponse list(long applicationId);
}
