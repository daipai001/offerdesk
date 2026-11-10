package com.offerdesk.module.user.job.domain.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.OffsetDateTime;

/**
 * 岗位决策结果：暂存（STASHED）/ 已投（APPLIED）/ 放弃（ABANDONED）。
 */
@JsonInclude(JsonInclude.Include.ALWAYS)
public record JobDecisionResponse(
        String id,
        String decision,
        @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd'T'HH:mm:ssXXX",
                timezone = "Asia/Shanghai") OffsetDateTime stashAt,
        String note) {
}
