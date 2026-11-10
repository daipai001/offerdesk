package com.offerdesk.module.user.application.domain.entity;

import java.time.LocalDateTime;

/**
 * interviews 表映射。同一轮次可以有多场面试，用 seq 区分。
 */
public class InterviewEntity {

    public Long id;
    public Long applicationId;
    public Long userId;
    public String round;
    public Integer seq;
    public LocalDateTime scheduledAt;
    public LocalDateTime completedAt;
    public String result;
    public String note;
    public LocalDateTime createdAt;
    public LocalDateTime updatedAt;
}
