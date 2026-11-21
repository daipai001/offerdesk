package com.offerdesk.module.admin.users.service;

import com.offerdesk.module.admin.requests.domain.vo.DeletionRequestVO;
import com.offerdesk.module.admin.requests.domain.vo.ExportRequestVO;
import com.offerdesk.module.admin.users.domain.vo.UserDetailVO;
import com.offerdesk.module.admin.users.domain.vo.UserPageVO;
import com.offerdesk.module.admin.users.domain.vo.UserSummaryVO;

public interface AdminUsersService {

    UserPageVO list(String q, String openid, String status, String consent, String cursor,
            Integer limit, Integer offset);
    UserDetailVO detail(long userId);
    UserSummaryVO updateStatus(long userId, String status, String reason, String ip);
    ExportRequestVO createExport(long userId, String format, String ip);
    DeletionRequestVO createDeletion(long userId, String reason, String ip);
}
