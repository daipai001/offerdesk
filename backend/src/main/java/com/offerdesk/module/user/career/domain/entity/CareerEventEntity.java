package com.offerdesk.module.user.career.domain.entity;

/** 职业方向转化事件。 */
public class CareerEventEntity {

    public Long id;
    public Long userId;
    public String eventType;
    public String directionCode;
    public Long jobId;
    public String source;
}
