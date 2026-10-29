package com.offerdesk.user.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * 接受优化建议请求：把选中的改写应用到来源版本快照，生成一个独立的新版本。
 */
public record ResumeOptimizationAcceptRequest(
        @NotBlank(message = "target_version_name 不能为空")
        @Size(max = 32, message = "target_version_name 最多 32 字") String targetVersionName,
        @NotEmpty(message = "selected_suggestion_ids 不能为空") List<String> selectedSuggestionIds,
        Boolean setDefault) {
}
