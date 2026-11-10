package com.offerdesk.module.user.match.service;

import com.offerdesk.module.user.match.domain.vo.AiAnalysisVO;

public interface AiAnalysisService {

    AiAnalysisVO get(long reportId);
    AiAnalysisVO generate(long reportId);
}
