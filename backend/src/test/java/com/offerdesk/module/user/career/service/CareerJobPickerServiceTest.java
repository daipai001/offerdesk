package com.offerdesk.module.user.career.service;

import com.offerdesk.common.api.BizException;
import com.offerdesk.common.web.RequestContext;
import com.offerdesk.module.user.career.domain.entity.CareerDirectionRow;
import com.offerdesk.module.user.job.domain.entity.JobEntity;
import com.offerdesk.module.user.career.mapper.CareerMarketMapper;
import com.offerdesk.module.user.job.mapper.JobMapper;
import com.offerdesk.module.user.career.domain.vo.CareerJobOptionsVO;
import com.offerdesk.module.user.career.domain.vo.CareerRecommendationVO;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.Test;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.Mock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.when;
import com.offerdesk.module.user.career.service.impl.CareerJobPickerServiceImpl;

/** 三级岗位选择器：先大类、再方向、最后才返回具体岗位。 */
@ExtendWith(MockitoExtension.class)
class CareerJobPickerServiceTest {

    @Mock
    private JobMapper jobMapper;

    @Mock
    private CareerMarketMapper careerMarketMapper;

    @Mock
    private CareerMarketService careerMarketService;

    @Mock
    private CareerDirectionMatchService careerDirectionMatchService;

    @Mock
    private CareerJobRecommendationService careerJobRecommendationService;

    private CareerJobPickerServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new CareerJobPickerServiceImpl(jobMapper, careerMarketMapper, careerMarketService,
                careerDirectionMatchService, careerJobRecommendationService);
        RequestContext.setUserId(58L);
    }

    @AfterEach
    void tearDown() {
        RequestContext.clear();
    }

    @Test
    void doesNotReturnFlatJobListWithoutSelection() {
        stubDirections();
        stubJobs();

        CareerJobOptionsVO result = service.options(null, null, null);

        assertEquals(2, result.families().size());
        assertTrue(result.jobs().isEmpty());
        assertEquals(2, result.families().get(0).jobCount());
        assertEquals(0, result.families().get(0).pendingCount());
        assertEquals(1, result.families().get(0).directions().get(0).jobCount());
    }

    @Test
    void returnsOnlyJobsInSelectedDirection() {
        stubDirections();
        stubJobs();
        when(careerDirectionMatchService.recommend(58L)).thenReturn(
                new CareerRecommendationVO("简历", 1, 1, true, List.of(), List.of()));
        when(careerJobRecommendationService.recommend(anyList(), isNull())).thenReturn(Map.of());

        CareerJobOptionsVO result = service.options("TECH", "BACKEND", null);

        assertEquals(1, result.jobs().size());
        assertEquals("Java 后端开发工程师", result.jobs().get(0).title());
        assertEquals("BACKEND", result.jobs().get(0).directionCode());
        assertTrue(result.jobs().get(0).ready());
    }

    @Test
    void returnsPendingJobsWhenOnlyFamilySelected() {
        stubDirections();
        stubJobs();

        CareerJobOptionsVO result = service.options("MARKETING_SALES", null, null);

        assertEquals(1, result.jobs().size());
        assertEquals("市场专员", result.jobs().get(0).title());
        assertTrue(result.jobs().get(0).directionPending());
        assertFalse(result.jobs().get(0).ready());
    }

    @Test
    void rejectsUnknownDirection() {
        stubDirections();

        assertThrows(BizException.class, () -> service.options(null, "NOT_A_DIRECTION", null));
    }

    private void stubDirections() {
        when(careerMarketMapper.listDirections()).thenReturn(List.of(
                direction("TECH", "技术研发", null),
                direction("MARKETING_SALES", "市场与销售", null),
                direction("BACKEND", "后端开发", "TECH"),
                direction("DATA_ANALYST", "数据分析", "TECH")));
    }

    private void stubJobs() {
        JobEntity javaJob = job(1L, "Java 后端开发工程师", "TECH", "PARSED", 88);
        JobEntity dataJob = job(2L, "数据分析师", "DATA", "PARSED", 72);
        JobEntity salesJob = job(3L, "市场专员", null, "PENDING", null);
        when(jobMapper.listForCareerPicker(58L, null, 500))
                .thenReturn(List.of(javaJob, dataJob, salesJob));
        when(careerMarketService.classifyJob("Java 后端开发工程师", "TECH"))
                .thenReturn(new CareerMarketService.JobClassification("TECH", "BACKEND", "UNKNOWN"));
        when(careerMarketService.classifyJob("数据分析师", "DATA"))
                .thenReturn(new CareerMarketService.JobClassification("TECH", "DATA_ANALYST", "UNKNOWN"));
        when(careerMarketService.classifyJob("市场专员", null))
                .thenReturn(new CareerMarketService.JobClassification("MARKETING_SALES", null, "UNKNOWN"));
    }

    private static CareerDirectionRow direction(String code, String name, String parent) {
        CareerDirectionRow row = new CareerDirectionRow();
        row.code = code;
        row.name = name;
        row.parentCode = parent;
        return row;
    }

    private static JobEntity job(long id, String title, String family, String status, Integer score) {
        JobEntity job = new JobEntity();
        job.id = id;
        job.title = title;
        job.company = "测试公司";
        job.city = "广州";
        job.jobFamily = family;
        job.parseStatus = status;
        job.decision = "STASHED";
        job.matchScore = score;
        return job;
    }
}
