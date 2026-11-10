package com.offerdesk.module.user.export.domain.entity;

import java.time.LocalDateTime;

/**
 * exports 表映射。当前为同步生成：创建后立即写文件并把状态置为 DONE。
 */
public class ExportTaskEntity {

    public Long id;
    public Long userId;
    public String scope;
    public String format;
    public String status;
    public Integer progress;
    public String fileKey;
    public Integer rowCount;
    public String errorType;
    public LocalDateTime expiresAt;
    public LocalDateTime createdAt;
}
