package com.offerdesk.module.admin.rules.domain.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Map;

/**
 * 编辑规则草稿（契约 PATCH /admin/rules/versions/{id}）。
 *
 * <p>只允许改 DRAFT：整份 snapshot 覆盖式替换（不是逐行接口），
 * 避免同一草稿被两个管理员按行交叉修改产生半更新状态。
 * note 传 null 表示保持原备注，传空串表示清空。
 */
public record RuleDraftUpdateRequest(
        @Size(max = 255, message = "note 最长 255 字") String note,
        @NotNull(message = "snapshot 不能为空") Map<String, Object> snapshot) {
}
