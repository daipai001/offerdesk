package com.offerdesk.module.user.match.domain.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

/**
 * 匹配报告。score = min(raw_score, cap_score)，cap_reason 说明是否因硬门槛封顶。
 * 每个要求项都带 judgement 和 evidence_item_id；没有证据时 evidence_item_id 为 null。
 */
@JsonInclude(JsonInclude.Include.ALWAYS)
public record MatchReportVO(
        String id,
        String jobId,
        String resumeVersionId,
        String resumeId,
        String resumeName,
        boolean resumeDeleted,
        String resumeVersionName,
        int score,
        int rawScore,
        boolean capped,
        Integer capScore,
        String capReason,
        Coverage coverage,
        Gate gate,
        List<MatchItem> items,
        List<GapItem> gaps,
        InputSnapshot inputSnapshot,
        String engine,
        String engineVersion,
        @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd'T'HH:mm:ssXXX",
                timezone = "Asia/Shanghai") OffsetDateTime createdAt) {

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record Coverage(BigDecimal weighted, BigDecimal totalWeight, BigDecimal ratio) {
    }

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record Gate(BigDecimal score, List<GateItem> items) {
    }

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record GateItem(String type, String judgement, String note) {
    }

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record MatchItem(
            String requirementId,
            String content,
            String reqType,
            boolean soft,
            boolean manual,
            int weight,
            String judgement,
            String evidenceItemId,
            String evidenceTitle,
            String reason) {
    }

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record GapItem(String requirementId, String title, String suggestion) {
    }

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record InputSnapshot(int jobVersion, String resumeVersion, List<String> resumeItemIds,
            String gateRulesVersion, Map<String, Object> profile) {
    }
}
