package com.offerdesk.module.admin.rules.domain.entity;

import java.time.LocalDateTime;
import com.offerdesk.module.admin.rules.service.AdminRuleService;

/**
 * rule_versions 行视图。
 *
 * <p>snapshot 保留 JSON 原文（出参前再解析）；created_by / published_by 是管理员邮箱。
 * 草稿内容以 snapshot.rules（schema v2 对象数组）为准，rule_count 取其长度；
 * 发布/回滚时由 AdminRuleService 把快照物化到 job_family_rules / skill_alias_rules。
 */
public class RuleVersionRowEntity {

    public long id;
    public String ruleType;
    public String version;
    public Integer versionNo;
    public String status;
    public Integer ruleCount;
    public String note;
    public String snapshot;
    public String createdBy;
    public String publishedBy;
    public Long createdByAdminId;
    public Long publishedByAdminId;
    public LocalDateTime createdAt;
    public LocalDateTime publishedAt;
    public LocalDateTime updatedAt;
}