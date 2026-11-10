package com.offerdesk.module.user.career.domain.vo;

import java.util.List;

/** 用户端职业大类及其细分方向。 */
public record CareerFamilyVO(String code, String name, String description,
        List<CareerDirectionVO> directions) {
}
