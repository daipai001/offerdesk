package com.offerdesk.common.api;

import org.springframework.http.HttpStatus;

/**
 * 业务错误码，与接口文档 1.6 保持一致。
 */
public enum ErrorCode {

    OK(0, HttpStatus.OK, "ok"),
    INVALID_PARAM(40001, HttpStatus.BAD_REQUEST, "参数校验失败"),
    UNAUTHORIZED(40101, HttpStatus.UNAUTHORIZED, "未登录或令牌失效"),
    FORBIDDEN(40301, HttpStatus.FORBIDDEN, "无权限"),
    NOT_FOUND(40401, HttpStatus.NOT_FOUND, "资源不存在或已删除"),
    METHOD_NOT_ALLOWED(40501, HttpStatus.METHOD_NOT_ALLOWED, "请求方法不支持"),
    ILLEGAL_TRANSITION(40901, HttpStatus.CONFLICT, "非法状态流转"),
    DUPLICATE_RESOURCE(40902, HttpStatus.CONFLICT, "重复资源"),
    VERSION_CONFLICT(40903, HttpStatus.CONFLICT, "版本冲突"),
    DUPLICATE_TOKEN_INVALID(40904, HttpStatus.CONFLICT, "判重令牌失效或已处理"),
    COOLING_NOT_EXPIRED(40905, HttpStatus.CONFLICT, "冷静期未结束"),
    RESOURCE_EXPIRED(41001, HttpStatus.GONE, "资源已过期"),
    FILE_TOO_LARGE(41301, HttpStatus.PAYLOAD_TOO_LARGE, "上传文件超过大小限制"),
    PARSE_FAILED(42201, HttpStatus.UNPROCESSABLE_ENTITY, "解析失败"),
    FILE_TYPE_UNSUPPORTED(42202, HttpStatus.UNPROCESSABLE_ENTITY, "文件类型不支持"),
    RATE_LIMITED(42901, HttpStatus.TOO_MANY_REQUESTS, "请求过于频繁"),
    INTERNAL_ERROR(50000, HttpStatus.INTERNAL_SERVER_ERROR, "服务器内部错误"),
    MODEL_UNAVAILABLE(50301, HttpStatus.SERVICE_UNAVAILABLE, "模型不可用，已降级"),
    PARSE_QUEUE_UNAVAILABLE(50302, HttpStatus.SERVICE_UNAVAILABLE, "解析队列暂不可用"),
    SERVICE_UNAVAILABLE(50303, HttpStatus.SERVICE_UNAVAILABLE, "服务暂时不可用，请稍后重试"),
    AI_CONSENT_REQUIRED(50304, HttpStatus.SERVICE_UNAVAILABLE, "尚未开启外部 AI 解析"),
    AI_BUDGET_EXCEEDED(50305, HttpStatus.SERVICE_UNAVAILABLE, "今日 AI 预算已用完");

    private final int code;
    private final HttpStatus httpStatus;
    private final String defaultMessage;

    ErrorCode(int code, HttpStatus httpStatus, String defaultMessage) {
        this.code = code;
        this.httpStatus = httpStatus;
        this.defaultMessage = defaultMessage;
    }

    public int code() {
        return code;
    }

    public HttpStatus httpStatus() {
        return httpStatus;
    }

    public String defaultMessage() {
        return defaultMessage;
    }
}
