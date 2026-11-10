package com.offerdesk.module.user.job.domain.dto;

import jakarta.validation.constraints.Size;

/**
 * 暂存岗位请求。note 可选，记录“等简历改完再投”等原因。
 */
public record JobStashRequest(@Size(max = 255, message = "note 最多 255 字") String note) {
}
