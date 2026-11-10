package com.offerdesk.module.user.resume.domain.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 创建岗位定制优化任务请求。report_id 为空时使用该岗位与来源版本的最新报告。
 */
public record ResumeOptimizationRequest(
        @NotBlank(message = "job_id 不能为空") String jobId,
        String reportId,
        @NotBlank(message = "source_resume_version_id 不能为空") String sourceResumeVersionId,
        String engine) {
}
