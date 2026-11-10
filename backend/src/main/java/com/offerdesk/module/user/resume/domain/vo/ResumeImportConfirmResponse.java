package com.offerdesk.module.user.resume.domain.vo;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * 确认导入后的结果，versionId 为新建的能力库快照版本。
 */
@JsonInclude(JsonInclude.Include.ALWAYS)
public record ResumeImportConfirmResponse(
        String importId,
        String status,
        String versionId,
        int itemCount) {
}
