package com.offerdesk.module.admin.requests.service;

import com.offerdesk.module.admin.requests.domain.vo.DeletionPageVO;
import com.offerdesk.module.admin.requests.domain.vo.DeletionRequestVO;
import com.offerdesk.module.admin.requests.domain.vo.ExportPageVO;
import com.offerdesk.module.admin.requests.domain.vo.ExportRequestVO;

public interface AdminDataRequestService {

    ExportPageVO listExports(String status, String cursor, Integer limit);
    ExportRequestVO exportDetail(long id);
    ExportRequestVO retryExport(long id, String ip);
    ExportRequestVO deliverExport(long id, String ip);
    DeletionPageVO listDeletions(String status, String cursor, Integer limit);
    DeletionRequestVO deletionDetail(long id);
    DeletionRequestVO approveDeletion(long id, String ip);
    DeletionRequestVO cancelDeletion(long id, String ip);
}
