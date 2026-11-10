package com.offerdesk.module.user.match.domain.entity;

import java.time.LocalDateTime;

/**
 * ai_analyses 表映射。content 保存模型输出的 JSON（summary/strengths/risks/actions），
 * 一个报告只保留一条最新分析，重复生成会覆盖。
 */
public class AiAnalysisEntity {

    public Long id;
    public Long userId;
    public Long reportId;
    public String kind;
    public String content;
    public String model;
    public LocalDateTime createdAt;
}
