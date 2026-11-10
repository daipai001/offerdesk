package com.offerdesk.module.user.account.domain.entity;

import java.time.LocalDateTime;

/**
 * users 表行映射。使用公有字段避免引入额外 ORM 注解。
 */
public class UserEntity {

    public Long id;
    public String openid;
    public String unionid;
    public String nickname;
    public String avatarUrl;
    public String city;
    public Boolean desensitizeBeforeParse;
    public Boolean aiConsent;
    public String status;
    public String agreementVersion;
    public LocalDateTime purgeAt;
    public LocalDateTime createdAt;
    public LocalDateTime updatedAt;
    public LocalDateTime deletedAt;
}
