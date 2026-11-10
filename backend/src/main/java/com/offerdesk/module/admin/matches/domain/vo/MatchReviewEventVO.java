package com.offerdesk.module.admin.matches.domain.vo;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.offerdesk.module.admin.audit.domain.entity.AuditLogEntity;
import java.time.OffsetDateTime;
import java.util.Map;
import com.offerdesk.common.util.AdminTime;
import com.offerdesk.module.admin.audit.domain.vo.AuditLogVO;

/**
 * 一条复核历史（从 audit_logs 的 MATCH_REVIEW 记录还原）。
 * meta 里存的是 from/to 状态与备注，均为脱敏摘要。
 */
public record MatchReviewEventVO(
        String id,
        OffsetDateTime at,
        String actor,
        String role,
        String fromStatus,
        String toStatus,
        String note,
        String result) {

    public static MatchReviewEventVO of(AuditLogEntity row, ObjectMapper objectMapper) {
        Map<String, Object> meta = parseMeta(row.meta, objectMapper);
        return new MatchReviewEventVO(
                Long.toString(row.id),
                AdminTime.toOffset(row.createdAt),
                AuditLogVO.actorOf(row),
                row.adminRole,
                meta == null ? null : asText(meta.get("from")),
                meta == null ? null : asText(meta.get("to")),
                meta == null ? null : asText(meta.get("note")),
                row.result);
    }

    private static String asText(Object value) {
        return value == null ? null : value.toString();
    }

    private static Map<String, Object> parseMeta(String meta, ObjectMapper objectMapper) {
        if (meta == null || meta.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(meta, new TypeReference<Map<String, Object>>() {
            });
        } catch (JsonProcessingException ex) {
            return null;
        }
    }
}