package com.offerdesk.module.user.capability.domain.entity;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** 用户能力证据快照行。 */
public class UserCapabilityEvidenceEntity {

    public Long id;
    public Long userId;
    public Long capabilityId;
    public String code;
    public String name;
    public String evidenceLevel;
    public BigDecimal confidence;
    public Integer evidenceCount;
    public String sources;
    public LocalDateTime lastUsedAt;
    public String sourceFingerprint;
}
