package com.offerdesk.module.user.account.domain.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * 用户画像：结构化字段 + 技能标签聚合 + 基础统计。
 */
@JsonInclude(JsonInclude.Include.ALWAYS)
public record UserProfileVO(
        String userId,
        BigDecimal yearsExperience,
        String highestDegree,
        String highestDegreeText,
        List<String> targetCities,
        String expectedSalary,
        List<String> targetFamilies,
        String seniority,
        String seniorityText,
        List<SkillItem> skills,
        Stats stats,
        Behavior behavior,
        @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd'T'HH:mm:ssXXX",
                timezone = "Asia/Shanghai") OffsetDateTime updatedAt) {

    public record SkillItem(String name, int count) {
    }

    public record Stats(int resumeItems, int skillCount, int applications, int interviews) {
    }

    /** 行为画像：按 PRD 的 21 天观察窗口计算转化率、Wilson 区间与偏好岗位族。 */
    public record Behavior(
            int applications,
            int maturedApplications,
            int interviewed,
            int maturedInterviewed,
            int offers,
            int maturedOffers,
            int rejections,
            int withdrawn,
            int interviewRate,
            int interviewRateLow,
            int interviewRateHigh,
            int offerRate,
            int offerRateLow,
            int offerRateHigh,
            List<FamilyCount> topFamilies) {
    }

    public record FamilyCount(String family, String text, int count) {
    }
}
