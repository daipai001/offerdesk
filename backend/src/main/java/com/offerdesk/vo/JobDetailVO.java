package com.offerdesk.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * 岗位详情。jdRaw 保留原文用于重新解析；requirements 为结构化要求项，
 * sources 预留原文定位，latestReport 预留给后续匹配报告。
 */
@JsonInclude(JsonInclude.Include.ALWAYS)
public record JobDetailVO(
        String id,
        String company,
        String title,
        String city,
        String salaryRange,
        String jobFamily,
        String parseStatus,
        String decision,
        Integer matchScore,
        String applicationId,
        LocalDateTime updatedAt,
        String jdRaw,
        @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd'T'HH:mm:ssXXX",
                timezone = "Asia/Shanghai") OffsetDateTime deadline,
        List<RequirementVO> requirements,
        List<Object> sources,
        Object latestReport,
        int version,
        BigDecimal parseConfidence) {
}
