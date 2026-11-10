package com.offerdesk.module.user.resume.domain.dto;

import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * 确认简历导入请求。items 为空时使用解析快照中的全部候选条目。
 */
public record ResumeImportConfirmRequest(
        @Size(max = 50, message = "单次最多确认 50 条") List<ResumeImportItem> items) {
}
