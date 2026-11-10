package com.offerdesk.module.user.job.scheduler;

import com.offerdesk.module.user.job.domain.entity.JobEntity;
import com.offerdesk.module.user.job.mapper.JobMapper;
import com.offerdesk.module.user.job.service.JobService;
import com.offerdesk.common.settings.service.SystemSettingsService;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.Test;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.Mock;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 解析失败自动重试：开关关闭时整轮不跑；开启时按候选逐个复用管理端重试逻辑。
 */
@ExtendWith(MockitoExtension.class)
class ParseRetrySchedulerTest {

    @Mock
    private JobMapper jobMapper;
    @Mock
    private JobService jobService;
    @Mock
    private SystemSettingsService systemSettingsService;

    private ParseRetryScheduler scheduler;

    @BeforeEach
    void setUp() {
        scheduler = new ParseRetryScheduler(jobMapper, jobService, systemSettingsService);
    }

    @Test
    void switchOffSkipsWholeRound() {
        when(systemSettingsService.autoRetryEnabled()).thenReturn(false);
        scheduler.retryFailedParses();
        verifyNoInteractions(jobMapper, jobService);
    }

    @Test
    void candidatesAreReparsedWithAutoEngine() {
        when(systemSettingsService.autoRetryEnabled()).thenReturn(true);
        JobEntity job = new JobEntity();
        job.id = 11L;
        job.userId = 9L;
        when(jobMapper.listParseRetryCandidates(any(LocalDateTime.class), eq(3), eq(5)))
                .thenReturn(List.of(job));
        when(jobService.reparseForAdmin(9L, 11L, "AUTO")).thenReturn("PARSED");

        scheduler.retryFailedParses();

        verify(jobService).reparseForAdmin(9L, 11L, "AUTO");
    }

    @Test
    void emptyCandidatesDoNothing() {
        when(systemSettingsService.autoRetryEnabled()).thenReturn(true);
        when(jobMapper.listParseRetryCandidates(any(LocalDateTime.class), anyInt(), anyInt()))
                .thenReturn(List.of());
        scheduler.retryFailedParses();
        verify(jobService, never()).reparseForAdmin(any(Long.class), any(Long.class), any());
    }
}
