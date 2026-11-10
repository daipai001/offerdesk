package com.offerdesk.module.user.match.domain.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.OffsetDateTime;

/**
 * 岗位详情里的最近报告摘要，只用于展示入口和分数，完整报告通过 /reports/{id} 读取。
 */
@JsonInclude(JsonInclude.Include.ALWAYS)
public record MatchReportSummaryVO(
        String id,
        String resumeId,
        String resumeName,
        boolean resumeDeleted,
        String resumeVersionId,
        String resumeVersionName,
        int score,
        int rawScore,
        boolean capped,
        Integer capScore,
        String capReason,
        @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd'T'HH:mm:ssXXX",
                timezone = "Asia/Shanghai") OffsetDateTime createdAt) {
}
