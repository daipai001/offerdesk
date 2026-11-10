package com.offerdesk.module.admin.career.domain.dto;

import jakarta.validation.constraints.Size;

/** 修正岗位标题簇的职业大类/方向。 */
public record CareerClusterUpdateRequest(
        @Size(max = 32, message = "职业大类编码过长") String familyCode,
        @Size(max = 32, message = "方向编码过长") String directionCode) {
}
