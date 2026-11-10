package com.offerdesk.module.user.job.domain.vo;

import java.math.BigDecimal;

/** 私人岗位能力抽取结果，可追溯到原要求项。 */
public record JobCapabilityVO(String code, String name, int importance,
        BigDecimal confidence, String requirementId, String requirementContent, String source) {
}
