package com.offerdesk.module.user.job.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 合并重复岗位：把本次 JD 作为已有岗位的新来源，并重新解析字段/要求项。
 * 已有投递、报告和时间线保持不变。
 */
public record JobMergeRequest(
        @NotBlank(message = "jd_raw 不能为空")
        @Size(max = 20000, message = "jd_raw 最多 20000 字符")
        String jdRaw,

        @Pattern(regexp = "TEXT|LINK|SCREENSHOT", message = "source_type 非法")
        String sourceType,

        @Size(max = 512, message = "source_url 最多 512 字符")
        String sourceUrl,

        @Size(max = 200, message = "title_hint 最多 200 字符")
        String titleHint) {
}
