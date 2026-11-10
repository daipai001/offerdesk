package com.offerdesk.module.user.resume.domain.dto;

import java.util.List;

/**
 * 简历导入的候选能力条目。上传解析后返回给前端确认，确认时才写入能力库。
 */
public record ResumeImportItem(
        String category,
        String title,
        String content,
        String metrics,
        List<String> skillTags) {
}
