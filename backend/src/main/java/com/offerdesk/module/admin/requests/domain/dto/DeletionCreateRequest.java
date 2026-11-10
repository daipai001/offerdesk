package com.offerdesk.module.admin.requests.domain.dto;

import jakarta.validation.constraints.Size;

/**
 * 创建删除工单请求。reason 可空，会同时写进工单与审计 meta。
 */
public record DeletionCreateRequest(
        @Size(max = 255, message = "reason 最长 255 字") String reason) {
}