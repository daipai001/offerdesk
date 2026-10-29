package com.offerdesk.admin.vo;

import com.offerdesk.admin.entity.DeletionRowEntity;
import com.offerdesk.admin.entity.ExportRowEntity;
import java.time.OffsetDateTime;

/**
 * 用户详情页的数据工单条目：导出与删除两类统一形状，type 区分。
 * 契约里 UserDetail.data_requests 是宽松对象数组，这里给出稳定结构。
 */
public record UserDataRequestVO(
        String type,
        String id,
        String status,
        String format,
        String reason,
        OffsetDateTime createdAt,
        OffsetDateTime purgeAt,
        OffsetDateTime expiresAt) {

    public static UserDataRequestVO of(ExportRowEntity row) {
        return new UserDataRequestVO("EXPORT", Long.toString(row.id), row.status, row.format, null,
                AdminTime.toOffset(row.createdAt), null, AdminTime.toOffset(row.expiresAt));
    }

    public static UserDataRequestVO of(DeletionRowEntity row) {
        return new UserDataRequestVO("DELETION", Long.toString(row.id), row.status, null, row.reason,
                AdminTime.toOffset(row.createdAt), AdminTime.toOffset(row.purgeAt), null);
    }
}