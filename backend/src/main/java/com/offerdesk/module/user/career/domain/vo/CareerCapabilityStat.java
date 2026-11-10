package com.offerdesk.module.user.career.domain.vo;

import java.math.BigDecimal;

/**
 * 方向/岗位能力标签。用户端只读取 code/name/tier，样本量和频率仅供管理端与服务端排序。
 */
public record CareerCapabilityStat(String code, String name, String tier, String source,
        Integer sampleCount, BigDecimal frequency, BigDecimal mustRatio) {
}
