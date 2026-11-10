package com.offerdesk.module.user.resume.domain.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * 岗位定制优化任务。建议只改写已有能力条目，不新增简历中没有的事实。
 */
@JsonInclude(JsonInclude.Include.ALWAYS)
public record ResumeOptimizationVO(
        String id,
        String jobId,
        String reportId,
        String sourceResumeVersionId,
        String targetResumeVersionId,
        String status,
        int progress,
        String summary,
        List<Suggestion> suggestions,
        List<String> selectedSuggestionIds,
        String engine,
        String engineVersion,
        String errorCode,
        @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd'T'HH:mm:ssXXX",
                timezone = "Asia/Shanghai") OffsetDateTime createdAt,
        @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd'T'HH:mm:ssXXX",
                timezone = "Asia/Shanghai") OffsetDateTime acceptedAt) {

    /** 单条改写建议；proposed 是替换后的完整正文。 */
    public record Suggestion(
            String id,
            String resumeItemId,
            String requirementId,
            String original,
            String proposed,
            String rationale,
            List<String> evidenceItemIds) {
    }
}
