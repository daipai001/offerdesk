package com.offerdesk.module.user.career.domain.entity;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** 公共岗位标题簇（去标识化后的岗位样本聚合）。 */
public class CareerTitleClusterEntity {

    public Long id;
    public String familyCode;
    public String directionCode;
    public String clusterKey;
    public String canonicalTitle;
    public Integer sampleCount;
    public BigDecimal confidence;
    public String status;
    public LocalDateTime lastSeenAt;
}
