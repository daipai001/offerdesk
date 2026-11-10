package com.offerdesk.common.api;

/**
 * 简单成功响应（契约 OkResponse：{ ok: true }），用于退出登录这类无数据返回的接口。
 */
public record OkVO(boolean ok) {

    public static OkVO success() {
        return new OkVO(true);
    }
}
