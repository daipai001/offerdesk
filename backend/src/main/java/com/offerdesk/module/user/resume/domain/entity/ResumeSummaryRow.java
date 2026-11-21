package com.offerdesk.module.user.resume.domain.entity;

import java.time.LocalDateTime;

/** 简历列表聚合行：一次查询带出默认版本、版本数和条目数，避免列表 N+1。 */
public class ResumeSummaryRow {

    public Long id;
    public String name;
    public Boolean isCurrent;
    public Integer itemCount;
    public Long defaultVersionId;
    public String defaultVersionName;
    public Integer versionCount;
    public LocalDateTime updatedAt;
}
