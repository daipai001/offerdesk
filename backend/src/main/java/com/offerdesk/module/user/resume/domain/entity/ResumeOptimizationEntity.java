package com.offerdesk.module.user.resume.domain.entity;

import java.time.LocalDateTime;

/**
 * resume_optimizations 表映射。suggestions / input_snapshot / selected_suggestion_ids 为 JSON 文本。
 * 接受建议时只写入新的简历版本快照，不修改来源版本。
 */
public class ResumeOptimizationEntity {

    public Long id;
    public Long userId;
    public Long jobId;
    public Long reportId;
    public Long sourceResumeVersionId;
    public Long targetResumeVersionId;
    public String status;
    public Integer progress;
    public String summary;
    public String suggestions;
    public String selectedSuggestionIds;
    public String inputSnapshot;
    public String engine;
    public String engineVersion;
    public String errorCode;
    public LocalDateTime createdAt;
    public LocalDateTime acceptedAt;
}
