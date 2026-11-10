package com.offerdesk.module.user.application.domain.entity;

import java.time.LocalDateTime;
/**
 * applications 表行映射。
 */
public class ApplicationEntity {

    public Long id;
    public Long userId;
    public Long jobId;
    public String applicationChannel;
    public String company;
    public String title;
    public String city;
    public String jobFamily;
    public String currentStatus;
    public LocalDateTime appliedAt;
    public LocalDateTime statusChangedAt;
    public Integer matchScore;
    public Long reportId;
    public Integer version;

    /** 投递时使用的简历版本及其所属简历，用于多简历展示。 */
    public Long resumeVersionId;
    public Long resumeId;
    public String resumeVersionName;
    public String resumeName;
    public LocalDateTime resumeDeletedAt;
}
