package com.offerdesk.common.api;

import com.offerdesk.common.web.RequestContext;

/**
 * 统一响应外层：{ code, message, data, request_id }。
 */
public record ApiResponse<T>(int code, String message, T data, String requestId) {

    public static <T> ApiResponse<T> ok(T data) {
        return new ApiResponse<>(ErrorCode.OK.code(), ErrorCode.OK.defaultMessage(), data,
                RequestContext.currentRequestId());
    }

    public static ApiResponse<Void> ok() {
        return ok(null);
    }

    public static <T> ApiResponse<T> error(ErrorCode errorCode, String message, T data) {
        return new ApiResponse<>(errorCode.code(), message, data, RequestContext.currentRequestId());
    }

    public static <T> ApiResponse<T> error(ErrorCode errorCode, String message) {
        return ApiResponse.<T>error(errorCode, message, null);
    }
}
