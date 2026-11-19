package com.offerdesk.module.user.job.domain.vo;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.offerdesk.module.user.job.domain.entity.JobEntity;
import java.time.LocalDateTime;

/**
 * 岗位列表项。数据库允许 company/title/city/salary_range 为空，
 * 这里显式输出 null，避免与 OpenAPI 的 nullable 契约不一致。
 */
@JsonInclude(JsonInclude.Include.ALWAYS)
public record JobSummary(
        String id,
        String company,
        String title,
        String city,
        String salaryRange,
        String parseStatus,
        String decision,
        Integer matchScore,
        String applicationId,
        LocalDateTime updatedAt) {

    public static JobSummary of(JobEntity row) {
        return new JobSummary(
                Long.toString(row.id),
                row.company,
                row.title,
                row.city,
                row.salaryRange,
                row.parseStatus,
                row.decision,
                row.matchScore,
                row.applicationId == null ? null : Long.toString(row.applicationId),
                row.updatedAt);
    }
}
