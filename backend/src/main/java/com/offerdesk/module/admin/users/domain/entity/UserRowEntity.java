package com.offerdesk.module.admin.users.domain.entity;

import java.time.LocalDateTime;

/**
 * 管理端用户目录行视图：users 基础列 + 列表需要的计数子查询。
 *
 * <p>刻意保留 openid 原文进实体，脱敏只发生在 VO 转换处 ——
 * 保证「哪个字段打码」这个问题只有一个答案。
 * 时间列全部是数据库 UTC 值，出参前由 VO 统一转东八区。
 */
public class UserRowEntity {

    public long id;
    public String nickname;
    public String openid;
    public String status;
    public Boolean aiConsent;
    public String disabledReason;
    public LocalDateTime createdAt;
    public LocalDateTime updatedAt;
    public LocalDateTime purgeAt;
    public Integer jobsCount;
    public Integer applicationsCount;
    public Boolean wechatConsent;
    /** 仅详情查询填充。 */
    public Integer resumeItemsCount;
}