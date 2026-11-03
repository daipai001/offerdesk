package com.offerdesk.user.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.offerdesk.common.api.BizException;
import com.offerdesk.common.web.RequestContext;
import com.offerdesk.user.dto.CareerEventRequest;

import com.offerdesk.user.entity.CareerEventEntity;
import com.offerdesk.user.entity.JobEntity;
import com.offerdesk.user.mapper.CareerEventMapper;
import com.offerdesk.user.mapper.CareerMarketMapper;
import com.offerdesk.user.mapper.JobMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** 漏斗事件：事件类型校验、岗位归属校验和方向自动补齐。 */
@ExtendWith(MockitoExtension.class)
class CareerEventServiceTest {

    @Mock
    private CareerEventMapper careerEventMapper;
    @Mock
    private CareerMarketMapper careerMarketMapper;
    @Mock
    private JobMapper jobMapper;
    @Mock
    private CareerMarketService careerMarketService;

    private CareerEventService service;

    @BeforeEach
    void setUp() {
        service = new CareerEventService(careerEventMapper, careerMarketMapper, jobMapper,
                careerMarketService);
        RequestContext.setUserId(58L);
    }

    @AfterEach
    void tearDown() {
        RequestContext.clear();
    }

    @Test
    void derivesDirectionFromJobWhenNotProvided() {
        JobEntity job = new JobEntity();
        job.id = 79L;
        job.title = "全栈开发工程师";
        job.jobFamily = "TECH";
        when(jobMapper.findById(58L, 79L)).thenReturn(job);
        when(careerMarketService.classifyJob("全栈开发工程师", "TECH"))
                .thenReturn(new CareerMarketService.JobClassification("TECH", "FULLSTACK", "UNKNOWN"));

        service.track(new CareerEventRequest("REPORT_GENERATE", null, 79L, "TEST"));

        ArgumentCaptor<CareerEventEntity> captor = ArgumentCaptor.forClass(CareerEventEntity.class);
        verify(careerEventMapper).insert(captor.capture());
        assertEquals("REPORT_GENERATE", captor.getValue().eventType);
        assertEquals("FULLSTACK", captor.getValue().directionCode);
        assertEquals(79L, captor.getValue().jobId);
        assertEquals("TEST", captor.getValue().source);
    }

    @Test
    void rejectsUnknownEventType() {
        assertThrows(BizException.class, () -> service.track(
                new CareerEventRequest("UNKNOWN", null, null, "TEST")));
    }
}
