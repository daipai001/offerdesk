package com.offerdesk.module.user.career.domain.vo;

import java.util.List;

/** 三级岗位选择器里的职业大类。 */
public record CareerFamilyOptionVO(String code, String name, int jobCount, int pendingCount,
        List<CareerDirectionOptionVO> directions) {
}
