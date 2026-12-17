package com.offerdesk.module.user.stats.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import com.offerdesk.common.web.RequestContext;
import com.offerdesk.module.user.application.domain.vo.ApplicationStageVO;
import com.offerdesk.module.user.application.mapper.ApplicationMapper;
import com.offerdesk.module.user.job.mapper.JobMapper;
import com.offerdesk.module.user.stats.domain.vo.ChannelCountVO;
import com.offerdesk.module.user.stats.domain.vo.StatsOverviewResponse;
import com.offerdesk.module.user.stats.service.impl.StatsServiceImpl;
import com.offerdesk.module.user.task.mapper.TaskMapper;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class StatsServiceTest {

    @Mock
    private ApplicationMapper applicationMapper;
    @Mock
    private JobMapper jobMapper;
    @Mock
    private TaskMapper taskMapper;

    private StatsServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new StatsServiceImpl(applicationMapper, jobMapper, taskMapper);
        RequestContext.setUserId(9L);
    }

    @AfterEach
    void tearDown() {
        RequestContext.clear();
    }

    @Test
    void overviewAggregatesFunnelChannelsAndMaturedRates() {
        when(jobMapper.countAll(9L)).thenReturn(12L);
        when(jobMapper.countByDecision(9L, "STASHED")).thenReturn(4L);
        when(taskMapper.countAllPending(9L)).thenReturn(3L);
        when(applicationMapper.countActive(9L)).thenReturn(5L);
        when(applicationMapper.listStages(9L)).thenReturn(List.of(
                stage(null, "OFFER"),
                stage(1L, "APPLIED"),
                stage(1L, "TECH1"),
                stage(2L, "OFFER"),
                stage(3L, "ASSESSMENT"),
                stage(4L, "VIEWED"),
                stage(4L, "UNKNOWN")));
        when(applicationMapper.listMaturedStages(eq(9L), any(LocalDateTime.class))).thenReturn(List.of(
                stage(1L, "ACCEPTED"),
                stage(1L, "VIEWED"),
                stage(2L, "HR"),
                stage(3L, "VIEWED")));
        when(applicationMapper.countByChannel(9L)).thenReturn(List.of(
                channel("BOSS", 2),
                channel(null, 1),
                channel(" ", 1),
                channel("REFERRAL", 1)));

        StatsOverviewResponse response = service.overview();

        assertEquals(12L, response.counts().jobs());
        assertEquals(5L, response.counts().activeApplications());
        assertEquals(3L, response.counts().pendingTasks());
        assertEquals(4L, response.counts().stashedJobs());
        assertEquals(4L, response.total());
        assertEquals(List.of(4L, 4L, 3L, 2L, 1L),
                response.funnel().stream().map(StatsOverviewResponse.FunnelStage::count).toList());
        assertEquals(3L, response.matured().total());
        assertEquals(List.of(3L, 3L, 2L, 2L, 1L),
                response.matured().funnel().stream().map(StatsOverviewResponse.FunnelStage::count).toList());
        assertEquals(new BigDecimal("0.6667"), response.matured().interviewRate());
        assertEquals(new BigDecimal("0.3333"), response.matured().offerRate());
        assertEquals(5, response.channels().size());
        assertEquals("BOSS", response.channels().get(0).channel());
        assertEquals(2L, response.channels().get(0).count());
        assertEquals("OTHER", response.channels().get(4).channel());
        assertEquals(2L, response.channels().get(4).count());
    }

    @Test
    void overviewHandlesEmptyData() {
        when(jobMapper.countAll(9L)).thenReturn(0L);
        when(jobMapper.countByDecision(9L, "STASHED")).thenReturn(0L);
        when(taskMapper.countAllPending(9L)).thenReturn(0L);
        when(applicationMapper.countActive(9L)).thenReturn(0L);
        when(applicationMapper.listStages(9L)).thenReturn(List.of());
        when(applicationMapper.listMaturedStages(eq(9L), any())).thenReturn(List.of());
        when(applicationMapper.countByChannel(9L)).thenReturn(List.of());

        StatsOverviewResponse response = service.overview();

        assertEquals(0L, response.total());
        assertEquals(BigDecimal.ZERO, response.matured().interviewRate());
        assertEquals(5, response.channels().size());
        assertEquals(0L, response.channels().stream().mapToLong(StatsOverviewResponse.ChannelStat::count).sum());
    }

    private static ApplicationStageVO stage(Long applicationId, String status) {
        ApplicationStageVO row = new ApplicationStageVO();
        row.applicationId = applicationId;
        row.status = status;
        return row;
    }

    private static ChannelCountVO channel(String name, long total) {
        ChannelCountVO row = new ChannelCountVO();
        row.channel = name;
        row.total = total;
        return row;
    }
}
