package com.offerdesk.module.user.capability.domain.vo;

import java.math.BigDecimal;
import java.util.List;

/** 用户能力画像中的一条能力。 */
public record UserCapabilityVO(String code, String name, String evidenceLevel,
        BigDecimal confidence, int evidenceCount, List<String> sources, boolean confirmed) {
}
