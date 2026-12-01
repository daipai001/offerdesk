package com.offerdesk.module.admin.assistant.support;

import java.util.Map;

/**
 * 一次问答允许发送给模型的脱敏上下文。
 *
 * <p>type 与 id 用于审计和前端回显；data 只包含聚合指标或截断后的摘要，
 * 不允许放简历、JD 全文、用户 ID、姓名、手机号、邮箱等原始数据。</p>
 */
public record AssistantContext(String type, Long id, Map<String, Object> data) {
}
