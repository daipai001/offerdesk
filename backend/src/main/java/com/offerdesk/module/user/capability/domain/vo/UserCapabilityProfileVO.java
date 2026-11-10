package com.offerdesk.module.user.capability.domain.vo;

import java.util.List;

/** 用户能力画像：来自当前简历的能力条目，不落重复表。 */
public record UserCapabilityProfileVO(String resumeName, int itemCount, int evidenceCount,
        List<UserCapabilityVO> capabilities, List<UserCapabilityVO> excluded) {
}
