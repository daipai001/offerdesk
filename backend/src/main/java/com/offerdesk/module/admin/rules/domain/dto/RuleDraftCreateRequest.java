package com.offerdesk.module.admin.rules.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.Map;

/**
 * 创建规则草稿（契约 POST /admin/rules/versions）。
 *
 * <p>snapshot 约定：{"rules": ["条目1", "条目2"]}。
 * rule_count 取 rules 数组长度；diff 也按该数组比较。
 */
public record RuleDraftCreateRequest(
        @NotBlank(message = "type 必填") String type,
        @NotBlank(message = "version 必填") @Size(max = 16, message = "version 最长 16 字") String version,
        @Size(max = 255, message = "note 最长 255 字") String note,
        Map<String, Object> snapshot) {
}