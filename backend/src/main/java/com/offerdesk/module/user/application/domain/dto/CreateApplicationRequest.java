package com.offerdesk.module.user.application.domain.dto;

import jakarta.validation.constraints.NotBlank;
import java.time.OffsetDateTime;
/**
 * 创建投递请求。report_id 指定时，匹配分和简历版本只从该报告复制；
 * 未指定 report_id 且未指定 resume_version_id 时，沿用该岗位最新报告；
 * 指定 resume_version_id 时只使用该简历版本，不会自动关联其他版本的报告。
 */
public record CreateApplicationRequest(
        @NotBlank(message = "job_id 不能为空") String jobId,
        String applicationChannel,
        OffsetDateTime appliedAt,
        String resumeVersionId,
        String reportId) {
}
