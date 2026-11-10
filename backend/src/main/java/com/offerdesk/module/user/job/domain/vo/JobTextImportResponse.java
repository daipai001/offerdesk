package com.offerdesk.module.user.job.domain.vo;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * 链接/截图导入结果：只返回可编辑文本，用户确认后再创建岗位。
 * sourceType 为 LINK / SCREENSHOT，便于前端回填来源。
 */
@JsonInclude(JsonInclude.Include.ALWAYS)
public record JobTextImportResponse(
        String sourceType,
        String sourceUrl,
        String title,
        String text,
        int charCount,
        String model) {
}
