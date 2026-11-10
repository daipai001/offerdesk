package com.offerdesk.module.admin.overview.service;

import com.offerdesk.module.admin.overview.domain.vo.OverviewVO;

public interface AdminOverviewService {

    OverviewVO overview(String from, String to);
}
