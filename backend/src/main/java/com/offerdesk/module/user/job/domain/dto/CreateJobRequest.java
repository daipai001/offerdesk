package com.offerdesk.module.user.job.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
/**
 * 粘贴 JD 创建岗位请求。
 */
public record CreateJobRequest(
        @NotBlank(message = "jd_raw 不能为空")
        @Size(max = 20000, message = "jd_raw 最多 20000 字符")
        String jdRaw,

        @Pattern(regexp = "BOSS|OFFICIAL|REFERRAL|GROUP|OTHER", message = "channel 非法")
        String channel,

        @Size(max = 512, message = "source_url 最多 512 字符")
        String sourceUrl,

        @Size(max = 200, message = "title_hint 最多 200 字符")
        String titleHint,

        /** 来源类型：TEXT / LINK / SCREENSHOT，默认 TEXT。 */
        @Pattern(regexp = "TEXT|LINK|SCREENSHOT", message = "source_type 非法")
        String sourceType,

        /** 创建后的归属：STASHED（暂存岗，默认）/ APPLIED（已投岗）/ ABANDONED（放弃岗）。 */
        @Pattern(regexp = "STASHED|APPLIED|ABANDONED", message = "decision 非法")
        String decision,

        /** decision=ABANDONED 时的放弃原因。 */
        @Pattern(regexp = "MISMATCH|LOCATION|SALARY|CLOSED|OTHER", message = "abandon_reason 非法")
        String abandonReason,

        /** 用户确认这是另一个岗位时，跳过完全相同的 JD 判重。 */
        Boolean ignoreDuplicate) {
}
