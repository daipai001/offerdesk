package com.offerdesk.module.user.job.domain.entity;

import java.math.BigDecimal;

/**
 * job_requirements 表行映射。
 */
public class RequirementEntity {

    public Long id;
    public Long userId;
    public Long jobId;
    public Long sourceId;
    public String content;
    public String reqType;
    public Integer weight;
    public BigDecimal confidence;
    public Integer sourceStart;
    public Integer sourceEnd;
    public Integer sortNo;
}
