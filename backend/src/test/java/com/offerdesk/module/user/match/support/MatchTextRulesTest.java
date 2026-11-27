package com.offerdesk.module.user.match.support;

import com.offerdesk.module.user.job.domain.entity.RequirementEntity;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** 学历 / 年限黄金用例：这些规则直接决定硬门槛，边界必须锁死。 */
class MatchTextRulesTest {

    @Test
    void requiredDegreeUsesLowestAcceptableLevel() {
        assertEquals(2, MatchTextRules.requiredDegreeLevel("本科及以上，硕士优先"));
        assertEquals(2, MatchTextRules.requiredDegreeLevel("本科或硕士"));
        assertEquals(3, MatchTextRules.requiredDegreeLevel("硕士及以上"));
        assertEquals(4, MatchTextRules.requiredDegreeLevel("博士"));
        assertEquals(1, MatchTextRules.requiredDegreeLevel("大专以上"));
        assertEquals(0, MatchTextRules.requiredDegreeLevel("不限学历"));
    }

    @Test
    void recognisesEnglishDegreeNames() {
        assertEquals(2, MatchTextRules.requiredDegreeLevel("Bachelor's degree or above"));
        assertEquals(3, MatchTextRules.requiredDegreeLevel("Master's degree"));
        assertEquals(4, MatchTextRules.requiredDegreeLevel("PhD preferred"));
        assertEquals(3, MatchTextRules.highestDegreeLevel("Bachelor, Master's in progress"));
    }

    @Test
    void highestDegreeUsesHighestEvidenceLevel() {
        assertEquals(3, MatchTextRules.highestDegreeLevel("本科，硕士在读"));
        assertEquals(4, MatchTextRules.highestDegreeLevel("本科、硕士、博士"));
        assertEquals(0, MatchTextRules.highestDegreeLevel("未填写学历"));
    }

    @Test
    void requiredYearsUsesRangeLowerBound() {
        assertYears("3", MatchTextRules.requiredYears("3-5年"));
        assertYears("1", MatchTextRules.requiredYears("1~3年"));
        assertYears("3", MatchTextRules.requiredYears("3年以上"));
        assertYears("3", MatchTextRules.requiredYears("3+ years"));
        assertYears("3", MatchTextRules.requiredYears("3 to 5 years"));
        assertYears("3", MatchTextRules.requiredYears("三年以上"));
        assertYears("3", MatchTextRules.requiredYears("3年开发经验，2年管理经验"));
    }

    @Test
    void upperBoundMeansNoMinimum() {
        assertYears("0", MatchTextRules.requiredYears("3年以下"));
        assertYears("0", MatchTextRules.requiredYears("3年以内"));
        assertYears("0", MatchTextRules.requiredYears("up to 5 years"));
    }

    @Test
    void ignoresNonExperienceYears() {
        assertNull(MatchTextRules.requiredYears("应届生，无经验要求"));
        assertNull(MatchTextRules.requiredYears("公司成立于2020年"));
        assertNull(MatchTextRules.requiredYears("15K·14薪"));
    }

    @Test
    void picksHardEducationRequirementAndIgnoresPreferredOne() {
        RequirementEntity preferredMaster = requirement(1L, "硕士优先", 1);
        RequirementEntity requiredBachelor = requirement(2L, "本科及以上", 3);

        RequirementEntity picked = MatchTextRules.pickHardEducationRequirement(
                List.of(preferredMaster, requiredBachelor), List.of("本科", "硕士"));

        assertEquals(2L, picked.id);
        assertNull(MatchTextRules.pickHardEducationRequirement(
                List.of(preferredMaster), List.of("本科", "硕士")));
    }

    @Test
    void picksHighestHardEducationRequirement() {
        RequirementEntity bachelor = requirement(1L, "本科", 3);
        RequirementEntity master = requirement(2L, "硕士", 3);

        RequirementEntity picked = MatchTextRules.pickHardEducationRequirement(
                List.of(bachelor, master), List.of("本科", "硕士"));

        assertEquals(2L, picked.id);
    }

    @Test
    void fallbackEducationRequirementWithWeightOneIsStillHard() {
        RequirementEntity fallbackBachelor = requirement(3L, "本科", 1);

        RequirementEntity picked = MatchTextRules.pickHardEducationRequirement(
                List.of(fallbackBachelor), List.of("本科", "硕士"));

        assertEquals(3L, picked.id);
    }

    @Test
    void mixedPreferredEducationRequirementKeepsHardRequirement() {
        RequirementEntity mixed = requirement(4L, "本科及以上，硕士优先", 3);

        RequirementEntity picked = MatchTextRules.pickHardEducationRequirement(
                List.of(mixed), List.of("本科", "硕士"));

        assertEquals(4L, picked.id);
        assertEquals(2, MatchTextRules.requiredDegreeLevel(mixed.content));
    }

    private static void assertYears(String expected, BigDecimal actual) {
        assertEquals(0, new BigDecimal(expected).compareTo(actual));
    }

    private static RequirementEntity requirement(long id, String content, int weight) {
        RequirementEntity entity = new RequirementEntity();
        entity.id = id;
        entity.content = content;
        entity.reqType = "EDUCATION";
        entity.weight = weight;
        return entity;
    }
}
