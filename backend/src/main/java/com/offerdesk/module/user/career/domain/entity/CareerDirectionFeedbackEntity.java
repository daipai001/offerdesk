package com.offerdesk.module.user.career.domain.entity;

import java.time.LocalDateTime;

/** 用户对职业方向的反馈。 */
public class CareerDirectionFeedbackEntity {

    public Long id;
    public Long userId;
    public String directionCode;
    public String feedback;
    public String note;
    public LocalDateTime updatedAt;
}
