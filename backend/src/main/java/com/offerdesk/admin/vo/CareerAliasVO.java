package com.offerdesk.admin.vo;

/** 能力别名合并结果。 */
public record CareerAliasVO(String alias, String normalizedAlias, String capabilityCode,
        String capabilityName) {
}
