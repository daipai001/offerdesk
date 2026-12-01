package com.offerdesk.module.user.job.support;

import com.offerdesk.module.user.job.domain.entity.JobEntity;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class JobDuplicateSupportTest {

    @Test
    void detectsSameCompanyTitleAndCityAfterNormalization() {
        JobEntity existing = job(1L, "广州云帆科技有限公司", "高级 Java 后端开发工程师", "广州");

        Long duplicate = JobDuplicateSupport.findDuplicate(
                List.of(existing), "广州云帆科技", "Java 后端开发工程师", "广州市");

        assertEquals(1L, duplicate);
    }

    @Test
    void doesNotMergeDifferentRolesAtSameCompany() {
        JobEntity existing = job(1L, "广州云帆科技有限公司", "Java 后端开发工程师", "广州");

        assertNull(JobDuplicateSupport.findDuplicate(
                List.of(existing), "广州云帆科技有限公司", "产品经理", "广州"));
    }

    @Test
    void doesNotMergeSameTitleAtDifferentCompanies() {
        JobEntity existing = job(1L, "广州云帆科技有限公司", "Java 后端开发工程师", "广州");

        assertNull(JobDuplicateSupport.findDuplicate(
                List.of(existing), "深圳星图数据有限公司", "Java 后端开发工程师", "广州"));
    }

    private static JobEntity job(long id, String company, String title, String city) {
        JobEntity entity = new JobEntity();
        entity.id = id;
        entity.company = company;
        entity.title = title;
        entity.city = city;
        return entity;
    }
}
