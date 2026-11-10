package com.offerdesk.module.admin.career.domain.entity;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** 管理端岗位标题簇列表/详情行。 */
public class CareerClusterRow {

    public Long id;
    public String familyCode;
    public String familyName;
    public String directionCode;
    public String directionName;
    public String canonicalTitle;
    public Integer sampleCount;
    public BigDecimal confidence;
    public String status;
    public LocalDateTime lastSeenAt;
    public Long coreCount;
    public Long importantCount;
}
