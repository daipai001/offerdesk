package com.offerdesk.module.user.application.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.offerdesk.common.api.BizException;
import com.offerdesk.common.web.RequestContext;
import com.offerdesk.module.user.application.domain.dto.ApplicationRevertRequest;
import com.offerdesk.module.user.application.domain.dto.ApplicationStatusUpdateRequest;
import com.offerdesk.module.user.application.domain.dto.CreateApplicationRequest;
import com.offerdesk.module.user.application.domain.entity.ApplicationEntity;
import com.offerdesk.module.user.application.domain.entity.ApplicationEventEntity;
import com.offerdesk.module.user.application.domain.vo.ApplicationStatusUpdateResponse;
import com.offerdesk.module.user.job.domain.entity.JobEntity;
import com.offerdesk.module.user.application.mapper.ApplicationMapper;
import com.offerdesk.module.user.application.mapper.InterviewMapper;
import com.offerdesk.module.user.job.mapper.JobMapper;
import com.offerdesk.module.user.match.mapper.MatchReportMapper;
import com.offerdesk.module.user.resume.mapper.ResumeMapper;
import com.offerdesk.module.user.application.mapper.ReviewMapper;
import com.offerdesk.module.user.task.mapper.TaskMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import java.util.List;
import com.offerdesk.module.user.task.service.ReminderService;
import com.offerdesk.module.user.task.service.TaskService;
import com.offerdesk.module.user.application.service.impl.ApplicationServiceImpl;

@ExtendWith(MockitoExtension.class)
class ApplicationServiceTest {

    @Mock
    private ApplicationMapper applicationMapper;
    @Mock
    private TaskMapper taskMapper;
    @Mock
    private TaskService taskService;
    @Mock
    private JobMapper jobMapper;
    @Mock
    private MatchReportMapper matchReportMapper;
    @Mock
    private ResumeMapper resumeMapper;
    @Mock
    private InterviewMapper interviewMapper;
    @Mock
    private ReviewMapper reviewMapper;
    @Mock
    private ReminderService reminderService;

    private ApplicationServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new ApplicationServiceImpl(applicationMapper, taskMapper, taskService, jobMapper,
                matchReportMapper, resumeMapper, interviewMapper, reviewMapper, reminderService);
        RequestContext.setUserId(9L);
    }

    @AfterEach
    void tearDown() {
        RequestContext.clear();
    }

    @Test
    void createRejectsAbandonedJob() {
        JobEntity job = new JobEntity();
        job.id = 7L;
        job.decision = "ABANDONED";
        when(jobMapper.findById(9L, 7L)).thenReturn(job);

        assertThrows(BizException.class, () -> service.create(
                new CreateApplicationRequest("7", "BOSS", null, null, null)));
        verify(applicationMapper, never()).insert(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void detailRejectsMissingApplication() {
        when(applicationMapper.findById(9L, 5L)).thenReturn(null);

        assertThrows(BizException.class, () -> service.detail(5L));
    }

    @Test
    void updateStatusRejectsInvalidStatus() {
        assertThrows(BizException.class, () -> service.updateStatus(5L,
                new ApplicationStatusUpdateRequest("NOT_A_STATUS", 1, null)));
        verify(applicationMapper, never()).findById(9L, 5L);
    }

    @Test
    void updateStatusRejectsStaleVersion() {
        when(applicationMapper.findById(9L, 5L)).thenReturn(application("APPLIED", 3));

        assertThrows(BizException.class, () -> service.updateStatus(5L,
                new ApplicationStatusUpdateRequest("VIEWED", 2, null)));
    }

    @Test
    void updateStatusRejectsIllegalTransition() {
        when(applicationMapper.findById(9L, 5L)).thenReturn(application("APPLIED", 1));

        assertThrows(BizException.class, () -> service.updateStatus(5L,
                new ApplicationStatusUpdateRequest("OFFER", 1, null)));
    }

    @Test
    void updateStatusAppendsEventAndCancelsSilenceTask() {
        when(applicationMapper.findById(9L, 5L)).thenReturn(application("APPLIED", 1));
        when(applicationMapper.updateStatus(eq(9L), eq(5L), eq("APPLIED"), eq("VIEWED"),
                eq(1), org.mockito.ArgumentMatchers.any())).thenReturn(1);
        when(applicationMapper.maxSeq(9L, 5L)).thenReturn(1);
        when(applicationMapper.listEvents(9L, 5L)).thenReturn(List.of(event(5L, "STATUS_CHANGE",
                "APPLIED", "VIEWED")));

        ApplicationStatusUpdateResponse response = service.updateStatus(5L,
                new ApplicationStatusUpdateRequest("VIEWED", 1, "moved"));

        assertEquals("VIEWED", response.currentStatus());
        assertEquals(2, response.version());
        verify(applicationMapper).insertEvent(eq(5L), eq(9L), eq(2), eq("STATUS_CHANGE"),
                eq("APPLIED"), eq("VIEWED"), eq("USER"), eq("moved"),
                org.mockito.ArgumentMatchers.any());
        verify(applicationMapper).cancelSilenceTask(9L, 5L);
    }

    @Test
    void revertRejectsWhenThereAreNoEvents() {
        when(applicationMapper.findById(9L, 5L)).thenReturn(application("VIEWED", 2));
        when(applicationMapper.listEvents(9L, 5L)).thenReturn(List.of());

        assertThrows(BizException.class, () -> service.revert(5L,
                new ApplicationRevertRequest(2)));
    }

    private static ApplicationEntity application(String status, int version) {
        ApplicationEntity application = new ApplicationEntity();
        application.id = 5L;
        application.userId = 9L;
        application.jobId = 7L;
        application.currentStatus = status;
        application.version = version;
        application.appliedAt = java.time.LocalDateTime.now(java.time.ZoneOffset.UTC);
        return application;
    }

    private static ApplicationEventEntity event(long applicationId, String type,
            String from, String to) {
        ApplicationEventEntity event = new ApplicationEventEntity();
        event.id = 10L;
        event.applicationId = applicationId;
        event.userId = 9L;
        event.seq = 2;
        event.eventType = type;
        event.fromStatus = from;
        event.toStatus = to;
        event.actor = "USER";
        event.occurredAt = java.time.LocalDateTime.now(java.time.ZoneOffset.UTC);
        return event;
    }
}
