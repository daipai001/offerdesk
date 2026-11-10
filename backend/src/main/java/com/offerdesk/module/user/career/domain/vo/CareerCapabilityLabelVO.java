package com.offerdesk.module.user.career.domain.vo;

/**
 * 用户端能力标签。刻意不包含样本量、精确频率和置信度，只保留名称与核心/重要/个别。
 */
public record CareerCapabilityLabelVO(String code, String name, String tier, String label) {
}
