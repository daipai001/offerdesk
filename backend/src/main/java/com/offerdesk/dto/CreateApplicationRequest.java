package com.offerdesk.dto;

import jakarta.validation.constraints.NotBlank;
import java.time.OffsetDateTime;
/**
 * 创建投递请求。report_id 指定时，匹配分和简历版本只从该报告复制；
 * 不指定时使用该岗位最新报告。resume_version_id 仅在没有任何报告时作为兜底。
 */
public record CreateApplicationRequest(
        @NotBlank(message = "job_id 不能为空") String jobId,
        String applicationChannel,
        OffsetDateTime appliedAt,
        String resumeVersionId,
        String reportId) {
}
