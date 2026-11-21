package com.offerdesk.module.user.match.domain.entity;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * match_reports 表映射。items / gaps / input_snapshot 为 JSON 文本，
 * 报告生成后不可修改，历史报告引用当时的简历版本快照。
 */
public class MatchReportEntity {

    public Long id;
    public Long userId;
    public Long jobId;
    public Long resumeVersionId;
    public Integer score;
    public Integer rawScore;
    public Boolean capped;
    public Integer capScore;
    public String capReason;
    public BigDecimal coverageWeighted;
    public BigDecimal coverageTotal;
    public BigDecimal coverageRatio;
    public BigDecimal gateScore;
    public String items;
    public String gaps;
    public String inputSnapshot;
    public String engine;
    public String engineVersion;
    public String reviewStatus;
    public Integer version;
    public LocalDateTime createdAt;

    /** 报告所属简历的展示信息；历史报告在简历软删后仍保留名称。 */
    public Long resumeId;
    public String resumeName;
    public String resumeVersionName;
    public LocalDateTime resumeDeletedAt;
}
