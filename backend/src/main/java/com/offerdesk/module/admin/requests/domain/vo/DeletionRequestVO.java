package com.offerdesk.module.admin.requests.domain.vo;

import com.offerdesk.module.admin.requests.domain.entity.DeletionRowEntity;
import java.time.OffsetDateTime;
import com.offerdesk.common.util.AdminTime;

/**
 * 删除工单出参（契约 DeletionRequest）。
 *
 * <p>purge_at 是冷静期结束时间：管理端创建的工单由平台清理任务在到期后执行物理清理，
 * 不允许任何接口提前清理（purge_user 存储过程有双重到期校验兜底）。
 * user_id / user_name 在用户清理后为 null，前端显示「已匿名用户」。
 */
public record DeletionRequestVO(
        String id,
        String userId,
        String userName,
        String status,
        String reason,
        String requestedByAdmin,
        OffsetDateTime purgeAt,
        String processedByAdmin,
        OffsetDateTime processedAt,
        OffsetDateTime createdAt) {

    public static DeletionRequestVO of(DeletionRowEntity row) {
        return new DeletionRequestVO(
                Long.toString(row.id),
                row.userId == null ? null : Long.toString(row.userId),
                row.userName,
                row.status,
                row.reason,
                row.requestedByAdmin,
                AdminTime.toOffset(row.purgeAt),
                row.processedByAdmin,
                AdminTime.toOffset(row.processedAt),
                AdminTime.toOffset(row.createdAt));
    }
}