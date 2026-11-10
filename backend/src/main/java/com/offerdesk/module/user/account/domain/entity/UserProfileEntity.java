package com.offerdesk.module.user.account.domain.entity;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * user_profiles 表映射。目标城市/岗位族以 JSON 数组字符串保存，由 Service 序列化。
 */
public class UserProfileEntity {

    public Long userId;
    public BigDecimal yearsExperience;
    public String highestDegree;
    public String targetCities;
    public String expectedSalary;
    public String targetFamilies;
    public String seniority;
    public LocalDateTime updatedAt;
}
