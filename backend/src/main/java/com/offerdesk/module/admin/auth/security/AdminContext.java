package com.offerdesk.module.admin.auth.security;

import com.offerdesk.common.api.BizException;
import com.offerdesk.common.api.ErrorCode;
import java.util.List;
import java.util.Set;
import com.offerdesk.common.web.RequestContext;

/**
 * 管理端请求上下文：认证通过后的 admin_id、角色与权限码。
 *
 * <p>刻意不复用 RequestContext：后者是用户端语义（requireUserId），
 * 两边混用会让「管理端代码误取用户身份」变成静默错误。业务层要写审计日志时，
 * 只能从这里拿 admin_id。
 */
public final class AdminContext {

    private static final ThreadLocal<Long> ADMIN_ID = new ThreadLocal<>();
    private static final ThreadLocal<Long> SESSION_ID = new ThreadLocal<>();
    private static final ThreadLocal<String> ADMIN_EMAIL = new ThreadLocal<>();
    private static final ThreadLocal<List<String>> ROLES = new ThreadLocal<>();
    private static final ThreadLocal<Set<String>> PERMISSIONS = new ThreadLocal<>();

    private AdminContext() {
    }

    public static void set(long adminId, long sessionId, String email, List<String> roles,
            Set<String> permissions) {
        ADMIN_ID.set(adminId);
        SESSION_ID.set(sessionId);
        ADMIN_EMAIL.set(email);
        ROLES.set(List.copyOf(roles));
        PERMISSIONS.set(Set.copyOf(permissions));
    }

    public static Long currentAdminId() {
        return ADMIN_ID.get();
    }

    /** 当前请求所属的会话 id（退出登录时吊销它）。 */
    public static long requireSessionId() {
        Long sessionId = SESSION_ID.get();
        if (sessionId == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        return sessionId;
    }

    /** 取当前管理员 id；未认证时抛未登录，避免业务代码做 null 判断。 */
    public static long requireAdminId() {
        Long adminId = ADMIN_ID.get();
        if (adminId == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        return adminId;
    }

    public static String currentEmail() {
        return ADMIN_EMAIL.get();
    }

    /** 当前管理员的角色码；未认证时返回空列表。 */
    public static List<String> currentRoles() {
        List<String> roles = ROLES.get();
        return roles == null ? List.of() : roles;
    }

    public static boolean hasPermission(String code) {
        Set<String> permissions = PERMISSIONS.get();
        return permissions != null && permissions.contains(code);
    }

    /** 缺权限直接 403；写操作的二次校验用它，不依赖拦截器单独兜底。 */
    public static void requirePermission(String code) {
        if (!hasPermission(code)) {
            throw new BizException(ErrorCode.FORBIDDEN, "缺少权限：" + code);
        }
    }

    public static void clear() {
        ADMIN_ID.remove();
        SESSION_ID.remove();
        ADMIN_EMAIL.remove();
        ROLES.remove();
        PERMISSIONS.remove();
    }
}