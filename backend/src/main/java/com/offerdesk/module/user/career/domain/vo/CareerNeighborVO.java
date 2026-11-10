package com.offerdesk.module.user.career.domain.vo;

/** 相邻方向：能力重叠与缺口。 */
public record CareerNeighborVO(String directionCode, String directionName,
        int overlapPercent, int sharedCount, int gapCount) {
}
