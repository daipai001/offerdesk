package com.offerdesk.module.admin.rules.domain.vo;

import com.offerdesk.module.admin.rules.domain.entity.RuleVersionRowEntity;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

/**
 * 规则版本详情（契约 RuleVersionDetail = RuleVersion + snapshot）。
 * snapshot 是创建草稿时提交的内容对象，解析后原样返回。
 */
public record RuleVersionDetailVO(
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
        OffsetDateTime updatedAt,
        Map<String, Object> snapshot) {

    public static RuleVersionDetailVO of(RuleVersionRowEntity row, Map<String, Object> snapshot) {
        RuleVersionVO summary = RuleVersionVO.of(row);
        return new RuleVersionDetailVO(
                summary.id(),
                summary.type(),
                summary.version(),
                summary.status(),
                summary.ruleCount(),
                summary.note(),
                summary.createdBy(),
                summary.publishedBy(),
                summary.createdAt(),
                summary.publishedAt(),
                summary.updatedAt(),
                snapshot);
    }
}