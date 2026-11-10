package com.offerdesk.module.user.resume.domain.entity;

import java.time.LocalDateTime;

/**
 * resume_imports 表映射。上传解析与确认入库共用。
 */
public class ResumeImportEntity {

    public Long id;
    public Long userId;
    public Long resumeId;
    public String originalName;
    public String mimeType;
    public Long fileSize;
    public String checksum;
    public String storageKey;
    public String rawTextKey;
    public String agreementVersion;
    public String status;
    public Integer progress;
    public String parsedSnapshot;
    public String parseEngine;
    public String errorCode;
    public Long confirmedVersionId;
    public LocalDateTime expiresAt;
    public LocalDateTime createdAt;
    public LocalDateTime confirmedAt;
}
