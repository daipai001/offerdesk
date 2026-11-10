package com.offerdesk.module.admin.career.domain.vo;

/** 能力别名合并结果。 */
public record CareerAliasVO(String alias, String normalizedAlias, String capabilityCode,
        String capabilityName) {
}
