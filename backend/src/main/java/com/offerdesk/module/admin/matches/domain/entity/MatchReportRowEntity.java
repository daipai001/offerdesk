package com.offerdesk.module.admin.matches.domain.entity;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 管理端「匹配质量」行视图：match_reports + 岗位标题/用户昵称/复核人邮箱。
 *
 * <p>刻意不查 items / gaps / input_snapshot 原文——管理端只展示分数、覆盖、门槛、
 * 证据条数与复核信息，模型输入快照属于用户原始内容，不出库。
 */
public class MatchReportRowEntity {

    public long id;
    public Long userId;
    public String userName;
    public Long jobId;
    public String jobTitle;
    public Integer score;
    public BigDecimal coverageRatio;
    public BigDecimal gateScore;
    public Integer evidenceCount;
    public String engine;
    public String reviewStatus;
    public String reviewedBy;
    public LocalDateTime reviewedAt;
    public String reviewNote;
    public LocalDateTime createdAt;
}