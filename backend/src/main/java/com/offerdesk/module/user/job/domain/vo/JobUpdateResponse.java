package com.offerdesk.module.user.job.domain.vo;

import java.util.List;

/**
 * 岗位字段人工修正结果。changedFields 只包含本次真正发生变化的字段。
 */
public record JobUpdateResponse(String id, int version, List<String> changedFields) {
}
