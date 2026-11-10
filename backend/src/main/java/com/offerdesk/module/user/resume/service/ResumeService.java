package com.offerdesk.module.user.resume.service;

import com.offerdesk.module.user.resume.domain.dto.ResumeImportItem;
import com.offerdesk.module.user.resume.domain.dto.ResumeItemCreateRequest;
import com.offerdesk.module.user.resume.domain.dto.ResumeItemUpdateRequest;
import com.offerdesk.module.user.resume.domain.entity.ResumeEntity;
import com.offerdesk.module.user.resume.domain.entity.ResumeVersionEntity;
import com.offerdesk.module.user.resume.domain.vo.ResumeBatchDeleteResponse;
import com.offerdesk.module.user.resume.domain.vo.ResumeDeleteResponse;
import com.offerdesk.module.user.resume.domain.vo.ResumeItemMutationResponse;
import com.offerdesk.module.user.resume.domain.vo.ResumeResponse;
import com.offerdesk.module.user.resume.domain.vo.ResumeSummaryVO;
import com.offerdesk.module.user.resume.domain.vo.ResumeVersionDetailVO;
import com.offerdesk.module.user.resume.domain.vo.ResumeVersionVO;
import java.util.List;

public interface ResumeService {

    int MAX_VERSIONS = 3;

    ResumeResponse overview();
    ResumeSummaryVO createResume(String rawName);
    ResumeSummaryVO renameResume(long id, String rawName);
    ResumeSummaryVO switchResume(long id);
    ResumeDeleteResponse deleteResume(long id);
    ResumeItemMutationResponse create(ResumeItemCreateRequest request);
    ResumeItemMutationResponse update(long id, ResumeItemUpdateRequest request);
    ResumeDeleteResponse delete(long id);
    ResumeBatchDeleteResponse deleteBatch(List<String> ids);
    ResumeVersionEntity importItems(long userId, long resumeId, List<ResumeImportItem> drafts);
    ResumeEntity currentResume(long userId);
    ResumeEntity findResumeIncludingDeleted(long userId, long id);
    ResumeVersionDetailVO versionDetail(long versionId);
    ResumeVersionVO switchVersion(long versionId);
    ResumeVersionVO overwriteVersionSnapshot(long versionId, String snapshotJson);
    ResumeVersionVO createVersion();
    ResumeDeleteResponse deleteVersion(long versionId);
    ResumeVersionEntity ensureMatchVersion(long userId);
}
