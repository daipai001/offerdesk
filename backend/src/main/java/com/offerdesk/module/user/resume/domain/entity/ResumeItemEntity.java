package com.offerdesk.module.user.resume.domain.entity;

import java.time.LocalDateTime;

/**
 * resume_items 表映射。skill_tags / raw_tags 在 MySQL 中是 JSON，
 * 这里保留字符串，由 Service 统一序列化和解析。
 */
public class ResumeItemEntity {

    public Long id;
    public Long userId;
    /** 条目所属简历；能力条目始终挂在某一份简历下。 */
    public Long resumeId;
    public String category;
    public String title;
    public String content;
    public String metrics;
    public String skillTags;
    public String rawTags;
    public Integer version;
    public LocalDateTime createdAt;
    public LocalDateTime updatedAt;
    public LocalDateTime deletedAt;
}
