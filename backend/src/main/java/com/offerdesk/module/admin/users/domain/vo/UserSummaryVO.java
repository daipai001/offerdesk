package com.offerdesk.module.admin.users.domain.vo;

import com.offerdesk.module.admin.users.domain.entity.UserRowEntity;
import java.time.OffsetDateTime;
import com.offerdesk.common.util.AdminTime;

/**
 * 用户摘要（脱敏）：列表与状态变更出参。
 *
 * <p>只有昵称、脱敏 openid、状态、计数与授权开关，没有任何简历/JD/模型内容。
 * last_active_at 用 users.updated_at 近似 —— 库里没有专门的活跃时间列，
 * 等有站活埋点后再替换数据源。
 */
public record UserSummaryVO(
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
        OffsetDateTime pendingDeleteAt) {

    public static UserSummaryVO of(UserRowEntity row) {
        return new UserSummaryVO(
                Long.toString(row.id),
                row.nickname == null ? "" : row.nickname,
                maskOpenid(row.openid),
                row.status,
                AdminTime.toOffset(row.createdAt),
                AdminTime.toOffset(row.updatedAt),
                row.jobsCount == null ? 0 : row.jobsCount,
                row.applicationsCount == null ? 0 : row.applicationsCount,
                Boolean.TRUE.equals(row.aiConsent),
                Boolean.TRUE.equals(row.wechatConsent),
                AdminTime.toOffset(row.purgeAt));
    }

    /** openid 属可识别信息：只留前 4 后 4，中段一律打码。 */
    static String maskOpenid(String openid) {
        if (openid == null || openid.isBlank()) {
            return "";
        }
        if (openid.length() <= 8) {
            return "****";
        }
        return openid.substring(0, 4) + "****" + openid.substring(openid.length() - 4);
    }
}