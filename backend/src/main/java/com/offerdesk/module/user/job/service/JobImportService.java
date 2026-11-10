package com.offerdesk.module.user.job.service;

import com.offerdesk.module.user.job.domain.dto.JobLinkImportRequest;
import com.offerdesk.module.user.job.domain.vo.JobTextImportResponse;
import org.springframework.web.multipart.MultipartFile;

public interface JobImportService {

    JobTextImportResponse importLink(JobLinkImportRequest request);
    JobTextImportResponse importImage(MultipartFile file);
}
