package com.offerdesk.module.admin.rules.service;

import com.offerdesk.module.admin.rules.domain.dto.RuleDraftCreateRequest;
import com.offerdesk.module.admin.rules.domain.dto.RuleDraftUpdateRequest;
import com.offerdesk.module.admin.rules.domain.vo.RuleDiffVO;
import com.offerdesk.module.admin.rules.domain.vo.RuleVersionDetailVO;
import com.offerdesk.module.admin.rules.domain.vo.RuleVersionPageVO;
import com.offerdesk.module.admin.rules.domain.vo.RuleVersionVO;

public interface AdminRuleService {

    RuleVersionPageVO list(String type);
    RuleVersionDetailVO detail(long id);
    RuleDiffVO diff(long id);
    RuleVersionVO createDraft(RuleDraftCreateRequest request, String ip);
    RuleVersionVO updateDraft(long id, RuleDraftUpdateRequest request, String ip);
    RuleVersionVO publish(long id, String ip);
    RuleVersionVO rollback(long id, String ip);
}
