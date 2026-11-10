package com.offerdesk.module.admin.rules.domain.vo;

import com.offerdesk.module.admin.rules.domain.entity.RuleVersionRowEntity;
import java.time.OffsetDateTime;

/**
 * 规则版本出参（契约 RuleVersion）。
 * 不返回 snapshot 原文，只有版本元数据；详细内容见 RuleVersionDetail。
 */
public record RuleVersionVO(
        String id,
        String type,
        String version,
        String status,
        int ruleCount,
        String note,
        String createdBy,
        String publishedBy,
        OffsetDateTime createdAt,
        OffsetDateTime publishedAt,
        OffsetDateTime updatedAt) {

    public static RuleVersionVO of(RuleVersionRowEntity row) {
        return new RuleVersionVO(
                Long.toString(row.id),
                row.ruleType,
                row.version,
                row.status,
                row.ruleCount == null ? 0 : row.ruleCount,
                row.note,
                row.createdBy,
                row.publishedBy,
                toOffset(row.createdAt),
                toOffset(row.publishedAt),
                toOffset(row.updatedAt));
    }

    static OffsetDateTime toOffset(java.time.LocalDateTime value) {
        return value == null ? null : value.atOffset(java.time.ZoneOffset.UTC);
    }
}