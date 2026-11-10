package com.offerdesk.module.admin.parses.service;

import com.offerdesk.module.admin.parses.domain.vo.ParseTaskDetailVO;
import com.offerdesk.module.admin.parses.domain.vo.ParseTaskPageVO;

public interface AdminParseService {

    ParseTaskPageVO list(String q, Long userId, String status, String engine, String cursor, Integer limit, Integer offset);
    ParseTaskDetailVO detail(long id);
    ParseTaskDetailVO retry(long logId, String ip);
    ParseTaskDetailVO ruleMode(long logId, String ip);
}
