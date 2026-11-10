package com.offerdesk.module.user.account.domain.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;

/**
 * 用户画像修改请求。字段为空表示不修改；目标城市/岗位族传空数组表示清空。
 */
public record UserProfileUpdateRequest(
        @DecimalMin(value = "0.0", message = "经验年限不能为负")
        @DecimalMax(value = "60.0", message = "经验年限不能超过 60 年")
        BigDecimal yearsExperience,

        @Pattern(regexp = "ASSOCIATE|BACHELOR|MASTER|DOCTOR", message = "highest_degree 非法")
        String highestDegree,

        @Size(max = 5, message = "目标城市最多 5 个")
        List<@Size(max = 32, message = "城市名过长") String> targetCities,

        @Size(max = 64, message = "期望薪资过长")
        String expectedSalary,

        @Size(max = 8, message = "目标岗位族最多 8 个")
        List<@Size(max = 32, message = "岗位族过长") String> targetFamilies,

        @Pattern(regexp = "JUNIOR|MID|SENIOR|LEAD", message = "seniority 非法")
        String seniority,

        /** 前端选择“未填写”时显式清空；null 仍表示不修改该字段。 */
        Boolean clearYearsExperience,
        Boolean clearHighestDegree,
        Boolean clearSeniority) {
}
