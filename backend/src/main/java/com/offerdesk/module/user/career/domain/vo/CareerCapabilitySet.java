package com.offerdesk.module.user.career.domain.vo;

import java.util.List;

/**
 * 一组带兜底来源的能力标签。
 *
 * <p>scope: CLUSTER / DIRECTION / FAMILY / BASELINE / JOB_REFERENCE
 * <p>source: OBSERVED / BASELINE / NONE
 */
public record CareerCapabilitySet(String scope, String familyCode, String directionCode,
        Long clusterId, int sampleCount, String source, List<CareerCapabilityStat> capabilities) {
}
