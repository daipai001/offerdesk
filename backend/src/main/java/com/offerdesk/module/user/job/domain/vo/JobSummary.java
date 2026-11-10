package com.offerdesk.module.user.job.domain.vo;

import com.fasterxml.jackson.annotation.JsonInclude;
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
}
