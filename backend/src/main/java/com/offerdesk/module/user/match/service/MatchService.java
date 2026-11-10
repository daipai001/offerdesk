package com.offerdesk.module.user.match.service;

import com.offerdesk.module.user.match.domain.dto.MatchItemJudgementRequest;
import com.offerdesk.module.user.match.domain.dto.MatchRequest;
import com.offerdesk.module.user.match.domain.vo.MatchReportListResponse;
import com.offerdesk.module.user.match.domain.vo.MatchReportVO;

public interface MatchService {

    MatchReportVO generate(long jobId, MatchRequest request);
    MatchReportVO get(long reportId);
    MatchReportListResponse listByJob(long jobId);
    MatchReportVO updateJudgement(long reportId, String requirementId, MatchItemJudgementRequest request);
}
