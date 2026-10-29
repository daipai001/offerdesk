package com.offerdesk.user.entity;

import java.time.LocalDateTime;

/**
 * 新建投递的最小写入模型。
 */
public class NewApplicationEntity {

    public Long id;
    public Long userId;
    public Long jobId;
    public String applicationChannel;
    public LocalDateTime appliedAt;
    public Long resumeVersionId;
    public Integer matchScore;
    public Long reportId;
}
