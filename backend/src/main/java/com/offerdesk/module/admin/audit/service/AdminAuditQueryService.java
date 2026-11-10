package com.offerdesk.module.admin.audit.service;

import com.offerdesk.module.admin.audit.domain.vo.AuditLogPageVO;
import com.offerdesk.module.admin.audit.domain.vo.AuditLogVO;
import com.offerdesk.module.admin.audit.domain.vo.CsvFile;

public interface AdminAuditQueryService {

    AuditLogPageVO list(String q, String action, String result, String from, String to, String cursor, Integer limit, Integer offset);
    AuditLogVO detail(long id);
    CsvFile exportCsv(String q, String action, String result, String from, String to, String ip);
}
