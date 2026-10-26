package com.offerdesk.common.web;

import com.offerdesk.common.api.BizException;
import com.offerdesk.common.api.ErrorCode;

/**
 * 单次请求上下文：request_id 与认证后的 user_id。
 * 业务代码不得从请求参数读取 user_id。
 */
public final class RequestContext {

    private static final ThreadLocal<String> REQUEST_ID = new ThreadLocal<>();
    private static final ThreadLocal<Long> USER_ID = new ThreadLocal<>();

    private RequestContext() {
    }

    public static void setRequestId(String requestId) {
        REQUEST_ID.set(requestId);
    }

    public static String currentRequestId() {
        return REQUEST_ID.get();
    }

    public static void setUserId(Long userId) {
        USER_ID.set(userId);
    }

    public static Long currentUserId() {
        return USER_ID.get();
    }

    public static long requireUserId() {
        Long userId = USER_ID.get();
        if (userId == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        return userId;
    }

    public static void clearUser() {
        USER_ID.remove();
    }

    public static void clear() {
        REQUEST_ID.remove();
        USER_ID.remove();
    }
}
