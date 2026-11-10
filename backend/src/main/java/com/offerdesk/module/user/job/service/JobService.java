package com.offerdesk.module.user.job.service;

import com.offerdesk.common.paging.CursorPage;
import com.offerdesk.module.user.job.domain.dto.CreateJobRequest;
import com.offerdesk.module.user.job.domain.dto.JobAbandonRequest;
import com.offerdesk.module.user.job.domain.dto.JobDecisionRequest;
import com.offerdesk.module.user.job.domain.dto.JobMergeRequest;
import com.offerdesk.module.user.job.domain.dto.JobStashRequest;
import com.offerdesk.module.user.job.domain.dto.JobUpdateRequest;
import com.offerdesk.module.user.job.domain.dto.ParseJobRequest;
import com.offerdesk.module.user.job.domain.dto.RequirementOpsRequest;
import com.offerdesk.module.user.job.domain.vo.JobCreatedResponse;
import com.offerdesk.module.user.job.domain.vo.JobDecisionResponse;
import com.offerdesk.module.user.job.domain.vo.JobDetailVO;
import com.offerdesk.module.user.job.domain.vo.JobSummary;
import com.offerdesk.module.user.job.domain.vo.JobUpdateResponse;
import com.offerdesk.module.user.job.domain.vo.ParseStatusVO;
import com.offerdesk.module.user.job.domain.vo.RequirementOpsResponse;

public interface JobService {

    JobCreatedResponse create(CreateJobRequest request);
    void deleteJob(long jobId);
    JobCreatedResponse merge(long jobId, JobMergeRequest request);
    CursorPage<JobSummary> list(String q, String parseStatus, String decision, Boolean hasApplication, Boolean archived, String jobFamily, Integer limit, String cursor);
    JobDetailVO detail(long jobId);
    JobDecisionResponse stash(long jobId, JobStashRequest request);
    JobDecisionResponse abandon(long jobId, JobAbandonRequest request);
    JobDecisionResponse changeDecision(long jobId, JobDecisionRequest request);
    ParseStatusVO parseJob(long jobId, ParseJobRequest request);
    ParseStatusVO parseStatus(long jobId);
    JobUpdateResponse update(long jobId, JobUpdateRequest request);
    RequirementOpsResponse updateRequirements(long jobId, RequirementOpsRequest request);
    String reparseForAdmin(long userId, long jobId, String engine);
}
