package com.offerdesk.module.user.job.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
/**
 * 岗位要求项批量增删改/拆分合并请求。
 */
public record RequirementOpsRequest(
        @NotNull(message = "version 不能为空") Integer version,
        @NotEmpty(message = "ops 不能为空")
        @Size(max = 50, message = "ops 最多 50 条") List<RequirementOp> ops) {

    public record RequirementOp(
            @NotBlank(message = "op 不能为空") String op,
            String id,
            @Size(max = 512, message = "content 最多 512 字符") String content,
            List<String> mergeIds) {
    }
}
