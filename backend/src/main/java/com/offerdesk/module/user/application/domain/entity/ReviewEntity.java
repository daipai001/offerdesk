package com.offerdesk.module.user.application.domain.entity;

import java.time.LocalDateTime;

/**
 * reviews 表映射。面试复盘原文保留，summary 预留给后续结构化摘要。
 */
public class ReviewEntity {

    public Long id;
    public Long applicationId;
    public Long userId;
    public String round;
    public String rawText;
    public String summary;
    public LocalDateTime createdAt;
}
