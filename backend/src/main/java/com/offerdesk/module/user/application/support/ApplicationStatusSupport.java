package com.offerdesk.module.user.application.support;

import java.util.Set;

/** 投递状态判断，供岗位模块等跨模块复用，避免依赖 Service 实现的静态方法。 */
public final class ApplicationStatusSupport {

    public static final Set<String> STATUSES = Set.of(
            "APPLIED", "VIEWED", "ASSESSMENT", "TECH1", "TECH2", "HR", "OFFER",
            "ACCEPTED", "DECLINED", "REJECTED", "WITHDRAWN", "NO_RESPONSE");
    public static final Set<String> WITHDRAWABLE = Set.of(
            "APPLIED", "VIEWED", "ASSESSMENT", "TECH1", "TECH2", "HR", "NO_RESPONSE");
    public static final Set<String> FINAL_STATUSES = Set.of(
            "WITHDRAWN", "REJECTED", "DECLINED", "ACCEPTED");

    private ApplicationStatusSupport() {
    }

    public static boolean isActive(String status) {
        return status != null && !FINAL_STATUSES.contains(status);
    }

    public static boolean isFinal(String status) {
        return status != null && FINAL_STATUSES.contains(status);
    }

    public static boolean isWithdrawable(String status) {
        return status != null && WITHDRAWABLE.contains(status);
    }
}
