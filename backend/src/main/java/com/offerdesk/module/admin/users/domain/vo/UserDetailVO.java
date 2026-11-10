package com.offerdesk.module.admin.users.domain.vo;

import com.offerdesk.module.admin.users.domain.entity.UserRowEntity;
import java.time.OffsetDateTime;
import java.util.List;
import com.offerdesk.module.admin.audit.domain.vo.AuditLogVO;
import com.offerdesk.module.user.account.domain.vo.UserSummary;

/**
 * 用户详情出参（契约 UserDetail = UserSummary + 附加字段）。
 *
 * <p>字段与 UserSummaryVO 完全平铺（契约用 allOf 合并），由 of() 统一从摘要派生，
 * 避免两处各写一遍脱敏逻辑。recent_audit 最多 5 条、data_requests 最多 10 条。
 */
public record UserDetailVO(
        String id,
        String name,
        String openidMasked,
        String status,
        OffsetDateTime createdAt,
        OffsetDateTime lastActiveAt,
        int jobsCount,
        int applicationsCount,
        boolean externalParseConsent,
        boolean wechatConsent,
        OffsetDateTime pendingDeleteAt,
        int resumeItemsCount,
        String disabledReason,
        List<AuditLogVO> recentAudit,
        List<UserDataRequestVO> dataRequests) {

    public static UserDetailVO of(UserRowEntity row, List<AuditLogVO> recentAudit,
            List<UserDataRequestVO> dataRequests) {
        UserSummaryVO summary = UserSummaryVO.of(row);
        return new UserDetailVO(
                summary.id(),
                summary.name(),
                summary.openidMasked(),
                summary.status(),
                summary.createdAt(),
                summary.lastActiveAt(),
                summary.jobsCount(),
                summary.applicationsCount(),
                summary.externalParseConsent(),
                summary.wechatConsent(),
                summary.pendingDeleteAt(),
                row.resumeItemsCount == null ? 0 : row.resumeItemsCount,
                row.disabledReason,
                recentAudit,
                dataRequests);
    }
}