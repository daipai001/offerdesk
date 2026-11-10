package com.offerdesk.module.user.job.domain.vo;

/**
 * 要求项批量操作结果。degradedItems 为解析降级后需要人工补全的条目数。
 */
public record RequirementOpsResponse(int version, int requirements, int degradedItems) {
}
