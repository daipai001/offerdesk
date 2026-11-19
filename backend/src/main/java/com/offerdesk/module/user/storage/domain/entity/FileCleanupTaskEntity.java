package com.offerdesk.module.user.storage.domain.entity;

import java.time.LocalDateTime;

/** 文件清理 outbox 行；只记录删除目标，不保存文件内容。 */
public class FileCleanupTaskEntity {

    public Long id;
    public Long userId;
    public String storageType;
    public String prefix;
    public String status;
    public Integer attempts;
    public String lastError;
    public LocalDateTime nextRetryAt;
    public LocalDateTime createdAt;
    public LocalDateTime updatedAt;
    public LocalDateTime completedAt;
}
