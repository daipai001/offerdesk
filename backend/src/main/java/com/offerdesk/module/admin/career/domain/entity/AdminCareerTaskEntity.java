package com.offerdesk.module.admin.career.domain.entity;

import java.time.LocalDateTime;

/** 管理端异步任务状态行。 */
public class AdminCareerTaskEntity {
    public String id;
    public String type;
    public String status;
    public Integer total;
    public Integer processed;
    public Integer succeeded;
    public Integer failed;
    public String message;
    public Long adminId;
    public String runningKey;
    public LocalDateTime startedAt;
    public LocalDateTime finishedAt;
}
