package com.offerdesk.module.user.resume.domain.vo;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

/**
 * 能力库首页数据。version / items / versions 都是「当前简历」的数据；
 * resumes 是用户全部简历（最多 3 份），用于顶部切换；resumeLimit 是允许的最大份数。
 */
@JsonInclude(JsonInclude.Include.ALWAYS)
public record ResumeResponse(
        ResumeVersionVO version,
        List<ResumeItemVO> items,
        List<ResumeVersionVO> versions,
        String defaultVersionId,
        ResumeSummaryVO resume,
        List<ResumeSummaryVO> resumes,
        int resumeLimit) {
}
