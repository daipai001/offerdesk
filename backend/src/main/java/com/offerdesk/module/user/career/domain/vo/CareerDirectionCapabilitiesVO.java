package com.offerdesk.module.user.career.domain.vo;

import java.util.List;

/**
 * 方向级常见能力。mode:
 * OBSERVED（公共样本足够）、BASELINE（数据积累中，基础参考）、JOB_REFERENCE（本次岗位参考）。
 */
public record CareerDirectionCapabilitiesVO(String directionCode, String directionName,
        String familyCode, String familyName, String mode, boolean accumulating,
        List<CareerCapabilityLabelVO> capabilities) {
}
