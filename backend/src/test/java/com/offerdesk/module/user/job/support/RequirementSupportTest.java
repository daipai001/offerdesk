package com.offerdesk.module.user.job.support;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RequirementSupportTest {

    @Test
    void softTraitRequirementsUseLowestScoringWeight() {
        assertTrue(RequirementSupport.isSoft("学习能力强，对新技术保持好奇心"));
        assertTrue(RequirementSupport.isSoft("自驱，对技术有热情"));
        assertTrue(RequirementSupport.isSoft("理解业务需求，能在导师指导下形成技术方案"));
        assertEquals(1, RequirementSupport.scoringWeight("自驱，对技术有热情", 3));
    }

    @Test
    void technicalRequirementsKeepTheirWeight() {
        assertFalse(RequirementSupport.isSoft("参与系统前后端开发与迭代"));
        assertFalse(RequirementSupport.isSoft("熟悉正则表达式和 SQL"));
        assertEquals(3, RequirementSupport.scoringWeight("参与系统前后端开发与迭代", 3));
        assertEquals(3, RequirementSupport.scoringWeight("熟悉数据库、HTTP、RESTful API、Git", 3));
    }

    @Test
    void softRequirementIsDetectedEvenWhenParserClassifiedItAsSkill() {
        assertTrue(RequirementSupport.isSoft("具备良好的沟通能力和团队协作精神"));
        assertEquals(1, RequirementSupport.scoringWeight("具备良好的沟通能力和团队协作精神", 3));
    }
}
