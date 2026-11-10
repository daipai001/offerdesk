package com.offerdesk.module.user.resume.service;

import com.offerdesk.module.user.resume.domain.dto.ResumeOptimizationAcceptRequest;
import com.offerdesk.module.user.resume.domain.dto.ResumeOptimizationRequest;
import com.offerdesk.module.user.resume.domain.vo.ResumeOptimizationVO;
import com.offerdesk.module.user.resume.domain.vo.ResumeVersionVO;

public interface ResumeOptimizationService {

    ResumeOptimizationVO create(ResumeOptimizationRequest request);
    ResumeOptimizationVO get(long id);
    ResumeVersionVO accept(long id, ResumeOptimizationAcceptRequest request);
}
