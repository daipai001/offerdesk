package com.offerdesk.module.user.capability.domain.entity;

import java.time.LocalDateTime;

/** 用户对某个能力的确认/排除。 */
public class UserCapabilityOverrideEntity {

    public Long id;
    public Long userId;
    public Long capabilityId;
    public String code;
    public String name;
    public String action;
    public String note;
    public LocalDateTime updatedAt;
}
