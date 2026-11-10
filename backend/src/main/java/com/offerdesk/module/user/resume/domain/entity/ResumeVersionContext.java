package com.offerdesk.module.user.resume.domain.entity;

import java.time.LocalDateTime;

/**
 * 简历版本及其所属简历的展示信息。
 * 历史报告和投递在简历被软删后仍需要显示简历名，因此这里不排除 deleted_at。
 */
public class ResumeVersionContext {

    public Long versionId;
    public Long resumeId;
    public String versionName;
    public String resumeName;
    public LocalDateTime resumeDeletedAt;
}
