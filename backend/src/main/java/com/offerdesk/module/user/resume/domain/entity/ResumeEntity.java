package com.offerdesk.module.user.resume.domain.entity;

import java.time.LocalDateTime;

/**
 * resumes 表映射。一个用户最多 3 份简历，is_current 标记当前正在编辑/匹配的那份，
 * 删除使用 deleted_at 软删，保证历史报告引用的版本仍可追溯。
 */
public class ResumeEntity {

    public Long id;
    public Long userId;
    public String name;
    public Boolean isCurrent;
    public LocalDateTime createdAt;
    public LocalDateTime updatedAt;
    public LocalDateTime deletedAt;
}
