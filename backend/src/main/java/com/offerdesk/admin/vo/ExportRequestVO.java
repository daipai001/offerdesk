package com.offerdesk.admin.vo;

import com.offerdesk.admin.entity.ExportRowEntity;
import java.time.OffsetDateTime;

/**
 * 导出工单出参（契约 ExportRequest）。
 *
 * <p>size_bytes 恒为 null —— exports 表没有文件字节数列，前端展示「—」。
 * user_id / user_name 在用户清理后为 null，前端显示「已匿名用户」。
 */
public record ExportRequestVO(
        String id,
        String userId,
        String userName,
        String format,
        String status,
        Long sizeBytes,
        String requestedByAdmin,
        OffsetDateTime createdAt,
        OffsetDateTime expiresAt,
        OffsetDateTime deliveredAt,
        String errorType) {

    public static ExportRequestVO of(ExportRowEntity row) {
        return new ExportRequestVO(
                Long.toString(row.id),
                row.userId == null ? null : Long.toString(row.userId),
                row.userName,
                row.format,
                row.status,
                null,
                row.requestedByAdmin,
                AdminTime.toOffset(row.createdAt),
                AdminTime.toOffset(row.expiresAt),
                AdminTime.toOffset(row.deliveredAt),
                row.errorType);
    }
}