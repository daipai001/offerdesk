package com.offerdesk.module.user.job.domain.vo;

/**
 * 解析进度。当前为同步解析，pollAfterMs 预留给后续异步解析轮询。
 */
public record ParseStatusVO(String taskId, String parseStatus, int progress, String stage, int pollAfterMs) {
}
