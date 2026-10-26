package com.offerdesk.entity;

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
    public String currentStatus;
    public LocalDateTime appliedAt;
    public LocalDateTime statusChangedAt;
    public Integer matchScore;
    public Long reportId;
    public Integer version;
}
