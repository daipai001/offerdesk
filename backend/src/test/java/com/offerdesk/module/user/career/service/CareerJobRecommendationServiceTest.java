package com.offerdesk.module.user.career.service;

import com.offerdesk.module.user.job.domain.entity.JobEntity;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** 推荐岗位标签：只给出下一步动作，不重新计算匹配分。 */
class CareerJobRecommendationServiceTest {

    private final CareerJobRecommendationService service = new CareerJobRecommendationService();

    @Test
    void pendingJobNeedsParseFirst() {
        JobEntity job = job("PENDING", null);
        assertEquals("PARSE_FIRST", service.recommend(job, null).label());
    }

    @Test
    void highScoreCanApplyDirectly() {
        JobEntity job = job("PARSED", 82);
        assertEquals("DIRECT", service.recommend(job, null).label());
    }

    @Test
    void lowScoreShouldVerifyDirection() {
        JobEntity job = job("PARSED", 48);
        assertEquals("VERIFY", service.recommend(job, null).label());
    }

    @Test
    void parsedJobWithoutReportNeedsReport() {
        JobEntity job = job("PARSED", null);
        assertEquals("NEED_REPORT", service.recommend(job, null).label());
    }

    private static JobEntity job(String status, Integer score) {
        JobEntity job = new JobEntity();
        job.id = 1L;
        job.title = "Java 后端开发工程师";
        job.parseStatus = status;
        job.matchScore = score;
        return job;
    }
}
