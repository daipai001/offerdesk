package com.offerdesk.module.user.job.domain.entity;

/**
 * job_family_rules 行视图：运营发布的岗位族规则。
 *
 * <p>family 是运营侧的族名（建议用六类族名或其中文名），keywords 是 JSON 数组文本。
 */
public class JobFamilyRuleEntity {

    public String family;
    /** JSON 数组文本，例如 ["小程序","前端"]。 */
    public String keywords;
}
