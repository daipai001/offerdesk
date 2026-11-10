package com.offerdesk.module.user.application.domain.entity;

import java.time.LocalDateTime;
/**
 * application_events 表行映射，状态事件只追加不删除。
 */
public class ApplicationEventEntity {

    public Long id;
    public Long applicationId;
    public Long userId;
    public Integer seq;
    public String eventType;
    public String fromStatus;
    public String toStatus;
    public String actor;
    public String note;
    public LocalDateTime occurredAt;
}
