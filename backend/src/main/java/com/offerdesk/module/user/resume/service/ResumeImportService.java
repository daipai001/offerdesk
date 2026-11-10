package com.offerdesk.module.user.resume.service;

import com.offerdesk.module.user.resume.domain.dto.ResumeImportConfirmRequest;
import com.offerdesk.module.user.resume.domain.vo.ResumeImportConfirmResponse;
import com.offerdesk.module.user.resume.domain.vo.ResumeImportVO;
import org.springframework.web.multipart.MultipartFile;

public interface ResumeImportService {

    ResumeImportVO upload(MultipartFile file);
    ResumeImportVO detail(long importId);
    ResumeImportConfirmResponse confirm(long importId, ResumeImportConfirmRequest request);
}
