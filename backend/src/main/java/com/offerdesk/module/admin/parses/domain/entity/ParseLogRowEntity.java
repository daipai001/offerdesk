package com.offerdesk.module.admin.parses.domain.entity;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 管理端「解析任务」行视图：analyzer_logs + 岗位/用户摘要。
 *
 * <p>job_title、company 可能为 null（岗位被删除后日志仍保留）；
 * jd_excerpt 只取岗位原文前 160 字，出参前再截断成更短的脱敏摘要。
 */
public class ParseLogRowEntity {

    public long id;
    public Long userId;
    public String userName;
    public Long jobId;
    public String jobTitle;
    public String company;
    public String engine;
    public Boolean success;
    public Integer latencyMs;
    public Integer tokensIn;
    public Integer tokensOut;
    public BigDecimal costCny;
    public String errorType;
    public Integer retryCount;
    public String parseTaskId;
    public String requestId;
    public BigDecimal avgConfidence;
    public String jdExcerpt;
    public LocalDateTime createdAt;
}