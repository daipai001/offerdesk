package com.offerdesk.module.admin.audit.domain.vo;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.offerdesk.module.admin.audit.domain.entity.AuditLogEntity;
import java.time.OffsetDateTime;
import java.util.Map;
import com.offerdesk.common.util.AdminTime;

/**
 * 审计记录出参（契约 AuditLog）。
 *
 * <p>actor 优先展示管理员邮箱（审计列表/详情查询会 JOIN admin_users），
 * 拿不到邮箱时退回「类型:id」，例如 ADMIN:1、USER:42。
 * resource 固定是「类型:id」的紧凑形式。meta 仍只包含资源 ID、计数、
 * 错误类型与脱敏摘要。
 */
public record AuditLogVO(
        String id,
        OffsetDateTime at,
        String actor,
        String role,
        String action,
        String resource,
        String userId,
        String requestId,
        String ip,
        String result,
        Map<String, Object> meta) {

    public static AuditLogVO of(AuditLogEntity row, ObjectMapper objectMapper) {
        return new AuditLogVO(
                Long.toString(row.id),
                AdminTime.toOffset(row.createdAt),
                actorOf(row),
                row.adminRole,
                row.action,
                resourceOf(row),
                row.userId == null ? null : Long.toString(row.userId),
                row.requestId,
                row.ip,
                row.result,
                parseMeta(row.meta, objectMapper));
    }

    /** 操作者展示：优先管理员邮箱，其次「类型:id」。CSV 导出复用同一口径。 */
    public static String actorOf(AuditLogEntity row) {
        if (row.actorEmail != null && !row.actorEmail.isBlank()) {
            return row.actorEmail;
        }
        if (row.adminId != null) {
            return "ADMIN:" + row.adminId;
        }
        // 管理员账号被物理删除后 FK 会 SET NULL，但 actor_type 仍是 ADMIN，不能误显示成 SYSTEM
        if ("ADMIN".equals(row.actorType)) {
            return "ADMIN(已删除)";
        }
        return row.userId != null ? "USER:" + row.userId : "SYSTEM";
    }

    public static String resourceOf(AuditLogEntity row) {
        return row.resourceId == null ? row.resourceType : row.resourceType + ":" + row.resourceId;
    }

    /** meta 是我们自己序列化写入的；历史行若解析失败按无 meta 返回，不阻断详情页。 */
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