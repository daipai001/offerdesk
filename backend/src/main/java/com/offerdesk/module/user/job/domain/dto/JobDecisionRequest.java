package com.offerdesk.module.user.job.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 调整岗位归属：暂存岗、已投岗、放弃岗之间切换。
 * 切到已投岗时可带投递渠道；切到放弃岗时可带放弃原因。
 */
public record JobDecisionRequest(
        @NotBlank(message = "decision 不能为空")
        @Pattern(regexp = "STASHED|APPLIED|ABANDONED", message = "decision 非法")
        String decision,

        @Pattern(regexp = "BOSS|OFFICIAL|REFERRAL|GROUP|OTHER", message = "channel 非法")
        String channel,

        @Pattern(regexp = "MISMATCH|LOCATION|SALARY|CLOSED|OTHER", message = "reason 非法")
        String reason,

        @Size(max = 255, message = "note 最多 255 字")
        String note) {
}
