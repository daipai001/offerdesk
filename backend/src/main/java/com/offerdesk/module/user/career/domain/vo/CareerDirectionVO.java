package com.offerdesk.module.user.career.domain.vo;

/** 用户端职业方向目录：职业大类 → 细分方向。 */
public record CareerDirectionVO(String code, String name, String description,
        String familyCode, String familyName) {
}
