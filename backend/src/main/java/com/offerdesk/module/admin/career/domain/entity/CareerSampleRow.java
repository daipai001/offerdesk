package com.offerdesk.module.admin.career.domain.entity;

import java.time.LocalDateTime;

/** 管理端岗位样本行。 */
public class CareerSampleRow {

    public Long id;
    public Long clusterId;
    public String normalizedTitle;
    public String company;
    public String city;
    public String salaryRange;
    public String seniority;
    public String status;
    public LocalDateTime firstSeenAt;
    public LocalDateTime lastSeenAt;
}
