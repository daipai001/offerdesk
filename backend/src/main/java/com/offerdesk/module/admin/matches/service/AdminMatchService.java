package com.offerdesk.module.admin.matches.service;

import com.offerdesk.module.admin.matches.domain.vo.MatchReportDetailVO;
import com.offerdesk.module.admin.matches.domain.vo.MatchReportPageVO;
import com.offerdesk.module.admin.matches.domain.vo.MatchReportVO;

public interface AdminMatchService {

    MatchReportPageVO list(String q, Long userId, String reviewStatus, Integer minScore, String cursor, Integer limit, Integer offset);
    MatchReportDetailVO detail(long id);
    MatchReportVO review(long id, String reviewStatus, String note, String ip);
}
