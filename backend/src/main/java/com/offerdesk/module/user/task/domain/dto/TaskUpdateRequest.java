package com.offerdesk.module.user.task.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
/**
 * 任务完成或跳过请求。
 */
public record TaskUpdateRequest(
        @NotBlank(message = "action 不能为空") String action,
        String result,
        @Size(max = 512, message = "note 不能超过 512 字") String note,
        @Size(max = 1024, message = "message 不能超过 1024 字") String message) {
}
