package com.offerdesk.module.user.resume.domain.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * 接受优化建议请求：把选中的改写应用到来源版本快照。
 *
 * <p>默认生成一个独立的新版本；传入 overwrite_version_id 时，改为原地覆盖该版本快照，
 * 用于版本已满且用户不想删除历史版本的情况。target_version_name 仅在新建版本时必填。</p>
 */
public record ResumeOptimizationAcceptRequest(
        @Size(max = 32, message = "target_version_name 最多 32 字") String targetVersionName,
        @NotEmpty(message = "selected_suggestion_ids 不能为空") List<String> selectedSuggestionIds,
        Boolean setDefault,
        String overwriteVersionId) {
}
