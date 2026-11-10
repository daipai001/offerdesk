package com.offerdesk.module.user.career.domain.vo;

import java.util.List;

/**
 * 三级岗位选择器：职业大类 → 细分方向 → 具体岗位。
 * 未选择大类/方向时 jobs 为空，避免前端直接展示全量平铺岗位。
 */
public record CareerJobOptionsVO(List<CareerFamilyOptionVO> families, List<CareerJobOptionVO> jobs,
        String familyCode, String directionCode, int total) {
}
