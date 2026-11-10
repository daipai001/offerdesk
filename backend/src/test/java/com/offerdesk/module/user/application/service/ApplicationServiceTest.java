package com.offerdesk.module.user.application.service;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.offerdesk.common.api.BizException;
import com.offerdesk.common.web.RequestContext;
import com.offerdesk.module.user.application.domain.dto.CreateApplicationRequest;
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
}
