package com.offerdesk.module.user.job.domain.entity;

import java.math.BigDecimal;

/** 私人岗位能力抽取行。 */
public class JobCapabilityExtractionEntity {

    public Long id;
    public Long userId;
    public Long jobId;
    public Long requirementId;
    public Long capabilityId;
    public String code;
    public String name;
    public Integer importance;
    public BigDecimal confidence;
    public String source;
    public String requirementContent;
}
