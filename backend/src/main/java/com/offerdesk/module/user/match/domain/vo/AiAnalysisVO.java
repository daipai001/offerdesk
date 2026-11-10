package com.offerdesk.module.user.match.domain.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * 匹配报告的 AI 解读。只解释报告和给行动建议，不包含也不修改匹配分。
 */
@JsonInclude(JsonInclude.Include.ALWAYS)
public record AiAnalysisVO(
        String reportId,
        String summary,
        List<String> strengths,
        List<String> risks,
        List<String> actions,
        String model,
        @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd'T'HH:mm:ssXXX",
                timezone = "Asia/Shanghai") OffsetDateTime createdAt) {
}
