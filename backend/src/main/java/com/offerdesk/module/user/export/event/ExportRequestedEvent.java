package com.offerdesk.module.user.export.event;

/**
 * 导出任务创建后的异步事件。事件只携带任务标识和生成参数，
 * 不把请求上下文或数据库实体传进工作线程。
 */
public record ExportRequestedEvent(long userId, long taskId, String scope, String format) {
}
