package com.offerdesk.module.admin.career.domain.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;

/** 把标题簇中的部分样本拆到新标题簇。 */
public record CareerClusterSplitRequest(
        @NotEmpty(message = "至少选择一个样本") List<String> sampleIds,
        @Size(max = 200, message = "新标题最多 200 字") String newTitle) {
}
