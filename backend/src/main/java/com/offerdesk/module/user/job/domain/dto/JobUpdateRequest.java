package com.offerdesk.module.user.job.domain.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.OffsetDateTime;
/**
 * 岗位字段人工修正请求，version 用于乐观锁。
 */
public record JobUpdateRequest(
        @Size(max = 128, message = "company 最多 128 字符") String company,
        @Size(max = 200, message = "title 最多 200 字符") String title,
        @Size(max = 64, message = "city 最多 64 字符") String city,
        @Size(max = 64, message = "salary_range 最多 64 字符") String salaryRange,
        OffsetDateTime deadline,
        @Size(max = 32, message = "job_family 最多 32 字符") String jobFamily,
        @NotNull(message = "version 不能为空") Integer version) {
}
