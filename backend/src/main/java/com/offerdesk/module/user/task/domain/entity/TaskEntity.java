package com.offerdesk.module.user.task.domain.entity;

import java.time.LocalDateTime;

/**
 * follow_up_tasks 表行映射，附带关联岗位的展示字段。
 */
public class TaskEntity {

    public Long id;
    public Long userId;
    public Long applicationId;
    public Long jobId;
    public String taskType;
    public LocalDateTime planAt;
    public String status;
    public LocalDateTime doneAt;
    public String result;
    public String note;
    public String suggestedMessage;
    public Integer snoozeCount;
    public String company;
    public String title;
}
