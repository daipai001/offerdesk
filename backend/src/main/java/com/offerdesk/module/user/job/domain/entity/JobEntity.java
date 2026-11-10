package com.offerdesk.module.user.job.domain.entity;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * jobs 表行映射。使用公有字段避免引入额外 ORM 注解。
 */
public class JobEntity {

    public Long id;
    public Long userId;
    public String channel;
    public String sourceUrl;
    public String jdRaw;
    public String dedupeHash;
    public String company;
    public String title;
    public String city;
    public String salaryRange;
    public LocalDateTime deadline;
    public String jobFamily;
    public String parseStatus;
    public String parseEngine;
    public BigDecimal avgConfidence;
    public Integer parseProgress;
    public String decision;
    public String decisionNote;
    public LocalDateTime stashAt;
    public Integer matchScore;
    public Long applicationId;
    public Integer version;
    public LocalDateTime createdAt;
    public LocalDateTime updatedAt;
}
