package com.offerdesk.module.user.application.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.offerdesk.common.api.BizException;
import com.offerdesk.common.paging.CursorCodec;
import com.offerdesk.common.util.UserTime;
import com.offerdesk.common.web.RequestContext;
import com.offerdesk.module.user.application.domain.dto.ApplicationRevertRequest;
import com.offerdesk.module.user.application.domain.dto.ApplicationStatusUpdateRequest;
import com.offerdesk.module.user.application.domain.dto.ApplicationWithdrawRequest;
import com.offerdesk.module.user.application.domain.dto.CreateApplicationRequest;
import com.offerdesk.module.user.application.domain.entity.ApplicationEntity;
import com.offerdesk.module.user.application.domain.entity.ApplicationEventEntity;
import com.offerdesk.module.user.application.domain.entity.InterviewEntity;
import com.offerdesk.module.user.application.domain.entity.NewApplicationEntity;
import com.offerdesk.module.user.application.domain.entity.ReviewEntity;
import com.offerdesk.module.user.application.domain.vo.ApplicationDetailResponse;
import com.offerdesk.module.user.application.domain.vo.ApplicationEventListResponse;
import com.offerdesk.module.user.application.domain.vo.ApplicationEventVO;
import com.offerdesk.module.user.application.domain.vo.ApplicationListResponse;
import com.offerdesk.module.user.application.domain.vo.ApplicationStatusUpdateResponse;
import com.offerdesk.module.user.application.domain.vo.ApplicationSummary;
import com.offerdesk.module.user.application.domain.vo.StatusCountVO;
import com.offerdesk.module.user.application.mapper.ApplicationMapper;
import com.offerdesk.module.user.application.mapper.InterviewMapper;
import com.offerdesk.module.user.application.mapper.ReviewMapper;
import com.offerdesk.module.user.application.service.impl.ApplicationServiceImpl;
import com.offerdesk.module.user.job.domain.entity.JobEntity;
import com.offerdesk.module.user.job.mapper.JobMapper;
import com.offerdesk.module.user.match.domain.entity.MatchReportEntity;
import com.offerdesk.module.user.match.mapper.MatchReportMapper;
import com.offerdesk.module.user.resume.domain.entity.ResumeEntity;
import com.offerdesk.module.user.resume.domain.entity.ResumeVersionContext;
import com.offerdesk.module.user.resume.domain.entity.ResumeVersionEntity;
import com.offerdesk.module.user.resume.mapper.ResumeMapper;
import com.offerdesk.module.user.task.domain.entity.TaskEntity;
import com.offerdesk.module.user.task.domain.vo.ReminderSettingsVO;
import com.offerdesk.module.user.task.domain.vo.TaskSummary;
import com.offerdesk.module.user.task.mapper.TaskMapper;
import com.offerdesk.module.user.task.service.ReminderService;
import com.offerdesk.module.user.task.service.TaskService;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DuplicateKeyException;

@ExtendWith(MockitoExtension.class)
class ApplicationServiceImplCoverageTest {

    private static final long USER_ID = 9L;
    private static final long APPLICATION_ID = 5L;
    private static final long JOB_ID = 7L;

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
        RequestContext.setUserId(USER_ID);
    }

    @AfterEach
    void tearDown() {
        RequestContext.clear();
    }

    @Test
    void listAppliesFiltersPaginationCursorNextTaskAndCounts() {
        LocalDate today = LocalDate.of(2026, 12, 18);
        ApplicationEntity first = application("APPLIED", 2);
        first.id = APPLICATION_ID;
        first.statusChangedAt = LocalDateTime.of(2026, 12, 16, 0, 0);
        first.appliedAt = LocalDateTime.of(2026, 12, 10, 2, 0);
        ApplicationEntity second = application("VIEWED", 1);
        second.id = 6L;
        second.appliedAt = LocalDateTime.of(2026, 12, 9, 2, 0);

        TaskEntity task = new TaskEntity();
        task.id = 30L;
        task.applicationId = APPLICATION_ID;
        TaskSummary taskSummary = new TaskSummary("30", "SILENT_7D", "5", "7", "Acme",
                OffsetDateTime.parse("2026-12-19T10:00:00+08:00"), 0, "PENDING");
        StatusCountVO count = new StatusCountVO();
        count.status = "APPLIED";
        count.total = 3;

        when(taskService.today()).thenReturn(today);
        when(applicationMapper.list(eq(USER_ID), eq(List.of("APPLIED", "VIEWED")), eq("TECH"),
                eq(true), eq(LocalDateTime.of(2026, 11, 30, 16, 0)), eq("java"),
                any(LocalDateTime.class), isNull(), isNull(), eq(2)))
                .thenReturn(List.of(first, second));
        when(taskMapper.listPendingByApplicationIds(USER_ID, List.of(APPLICATION_ID)))
                .thenReturn(List.of(task));
        when(taskService.toSummary(task, today)).thenReturn(taskSummary);
        when(applicationMapper.counts(USER_ID)).thenReturn(List.of(count));

        ApplicationListResponse response = service.list(" APPLIED , VIEWED ", " TECH ", true,
                "2026-12-01", " java ", 1, null);

        assertEquals(1, response.items().size());
        ApplicationSummary summary = response.items().get(0);
        assertEquals("5", summary.id());
        assertEquals("7", summary.jobId());
        assertEquals("BOSS", summary.applicationChannel());
        assertEquals("Acme", summary.company());
        assertEquals("后端开发", summary.title());
        assertEquals("上海", summary.city());
        assertEquals(2, summary.daysSinceChange());
        assertEquals(taskSummary, summary.nextTask());
        assertEquals("APPLIED", summary.currentStatus());
        assertEquals("2026-12-10T10:00+08:00", summary.appliedAt().toString());
        assertEquals(80, summary.matchScore());
        assertEquals("88", summary.reportId());
        assertEquals("3", summary.resumeId());
        assertEquals("主简历", summary.resumeName());
        assertEquals("20", summary.resumeVersionId());
        assertEquals("v1", summary.resumeVersionName());
        assertFalse(summary.resumeDeleted());
        assertEquals(2, summary.version());
        assertEquals(Map.of("APPLIED", 3L), response.counts());

        String expectedCursor = CursorCodec.encode(first.appliedAt.toString(), first.id);
        assertEquals(expectedCursor, response.nextCursor());
        assertEquals(APPLICATION_ID, CursorCodec.decode(response.nextCursor()).id());
    }

    @Test
    void listHandlesEmptyResultAndBlankFilters() {
        LocalDate today = LocalDate.of(2026, 12, 18);
        when(taskService.today()).thenReturn(today);
        when(applicationMapper.list(eq(USER_ID), eq(List.of()), isNull(), eq(false), isNull(),
                isNull(), any(LocalDateTime.class), isNull(), isNull(), eq(21)))
                .thenReturn(List.of());
        when(applicationMapper.counts(USER_ID)).thenReturn(List.of());

        ApplicationListResponse response = service.list("", "  ", false, "   ", null, null, "  ");

        assertTrue(response.items().isEmpty());
        assertNull(response.nextCursor());
        assertTrue(response.counts().isEmpty());
        verify(taskMapper, never()).listPendingByApplicationIds(anyLong(), anyList());
    }

    @Test
    void listRejectsInvalidStatusAppliedAfterLimitAndCursor() {
        assertThrows(BizException.class, () -> service.list("APPLIED,UNKNOWN", null, null, null,
                null, null, null));
        assertThrows(BizException.class, () -> service.list(null, null, null, "2026/12/01", null,
                null, null));
        assertThrows(BizException.class, () -> service.list(null, null, null, null, null, 0, null));
        assertThrows(BizException.class, () -> service.list(null, null, null, null, null, null,
                "not-a-cursor"));
    }

    @Test
    void createUsesExplicitReportAndSchedulesSilenceTask() {
        OffsetDateTime appliedAtInput = OffsetDateTime.parse("2026-12-10T10:00:00+08:00");
        LocalDateTime appliedAtUtc = appliedAtInput.withOffsetSameInstant(ZoneOffset.UTC)
                .toLocalDateTime();
        LocalDate today = LocalDate.of(2026, 12, 18);
        JobEntity job = job();
        MatchReportEntity report = report(88L, JOB_ID, 20L, 77);
        ApplicationEntity saved = application("APPLIED", 1);
        saved.id = 55L;

        when(jobMapper.findById(USER_ID, JOB_ID)).thenReturn(job);
        when(applicationMapper.findIdByJob(USER_ID, JOB_ID)).thenReturn(null);
        when(matchReportMapper.findById(USER_ID, 88L)).thenReturn(report);
        when(resumeMapper.findVersionContext(USER_ID, 20L)).thenReturn(activeContext());
        when(applicationMapper.insert(any(NewApplicationEntity.class))).thenAnswer(invocation -> {
            NewApplicationEntity entity = invocation.getArgument(0);
            entity.id = 55L;
            return 1;
        });
        when(reminderService.get()).thenReturn(reminder(7));
        when(applicationMapper.findById(USER_ID, 55L)).thenReturn(saved);
        when(taskMapper.listPendingByApplicationIds(USER_ID, List.of(55L))).thenReturn(List.of());
        when(taskService.today()).thenReturn(today);

        ApplicationSummary result = service.create(new CreateApplicationRequest("7", " boss ",
                appliedAtInput, null, "88"));

        assertEquals("55", result.id());
        ArgumentCaptor<NewApplicationEntity> insertCaptor = ArgumentCaptor.forClass(NewApplicationEntity.class);
        verify(applicationMapper).insert(insertCaptor.capture());
        NewApplicationEntity inserted = insertCaptor.getValue();
        assertEquals("BOSS", inserted.applicationChannel);
        assertEquals(appliedAtUtc, inserted.appliedAt);
        assertEquals(88L, inserted.reportId);
        assertEquals(77, inserted.matchScore);
        assertEquals(20L, inserted.resumeVersionId);
        verify(applicationMapper).insertEvent(55L, USER_ID, 1, "CREATED", null, "APPLIED",
                "USER", null, appliedAtUtc);
        verify(jobMapper).markApplied(USER_ID, JOB_ID);
        verify(taskMapper).completePendingByJob(USER_ID, JOB_ID, "DEADLINE", appliedAtUtc);
        LocalDateTime planAt = appliedAtUtc.plusDays(7);
        String expectedKey = USER_ID + ":APPLICATION:55:SILENT_7D:"
                + planAt.atOffset(ZoneOffset.UTC).atZoneSameInstant(UserTime.ZONE).toLocalDate();
        verify(taskMapper).insertSilenceTask(USER_ID, 55L, JOB_ID, planAt, expectedKey);
    }

    @Test
    void createWithSelectedResumeVersionSkipsReportAndSilenceWhenDisabled() {
        LocalDate today = LocalDate.of(2026, 12, 18);
        JobEntity job = job();
        ResumeVersionEntity version = new ResumeVersionEntity();
        version.id = 20L;
        ApplicationEntity saved = application("APPLIED", 1);
        saved.id = 56L;
        saved.jobId = JOB_ID;
        saved.reportId = null;
        saved.matchScore = null;
        saved.resumeVersionId = 20L;

        when(jobMapper.findById(USER_ID, JOB_ID)).thenReturn(job);
        when(applicationMapper.findIdByJob(USER_ID, JOB_ID)).thenReturn(null);
        when(resumeMapper.findActiveVersion(USER_ID, 20L)).thenReturn(version);
        when(applicationMapper.insert(any(NewApplicationEntity.class))).thenAnswer(invocation -> {
            NewApplicationEntity entity = invocation.getArgument(0);
            entity.id = 56L;
            return 1;
        });
        when(reminderService.get()).thenReturn(reminder(0));
        when(applicationMapper.findById(USER_ID, 56L)).thenReturn(saved);
        when(taskMapper.listPendingByApplicationIds(USER_ID, List.of(56L))).thenReturn(List.of());
        when(taskService.today()).thenReturn(today);

        ApplicationSummary result = service.create(new CreateApplicationRequest("7", null, null,
                "20", " "));

        assertEquals("56", result.id());
        ArgumentCaptor<NewApplicationEntity> captor = ArgumentCaptor.forClass(NewApplicationEntity.class);
        verify(applicationMapper).insert(captor.capture());
        assertEquals("OTHER", captor.getValue().applicationChannel);
        assertNull(captor.getValue().reportId);
        assertNull(captor.getValue().matchScore);
        assertEquals(20L, captor.getValue().resumeVersionId);
        verify(matchReportMapper, never()).findById(anyLong(), anyLong());
        verify(matchReportMapper, never()).findLatestByJob(anyLong(), anyLong());
        verify(taskMapper, never()).insertSilenceTask(anyLong(), anyLong(), anyLong(), any(), anyString());
    }

    @Test
    void createIgnoresDeletedLatestReportAndFallsBackToCurrentResumeVersion() {
        LocalDate today = LocalDate.of(2026, 12, 18);
        JobEntity job = job();
        MatchReportEntity latest = report(88L, JOB_ID, 20L, 77);
        ResumeEntity current = resume(3L);
        ResumeVersionEntity defaultVersion = new ResumeVersionEntity();
        defaultVersion.id = 30L;
        ApplicationEntity saved = application("APPLIED", 1);
        saved.id = 57L;
        saved.jobId = JOB_ID;
        saved.reportId = null;
        saved.matchScore = null;
        saved.resumeVersionId = 30L;

        when(jobMapper.findById(USER_ID, JOB_ID)).thenReturn(job);
        when(applicationMapper.findIdByJob(USER_ID, JOB_ID)).thenReturn(null);
        when(matchReportMapper.findLatestByJob(USER_ID, JOB_ID)).thenReturn(latest);
        ResumeVersionContext deletedContext = activeContext();
        deletedContext.resumeDeletedAt = LocalDateTime.of(2026, 12, 1, 0, 0);
        when(resumeMapper.findVersionContext(USER_ID, 20L)).thenReturn(deletedContext);
        when(resumeMapper.findCurrentResume(USER_ID)).thenReturn(current);
        when(resumeMapper.findDefaultVersion(USER_ID, 3L)).thenReturn(defaultVersion);
        when(applicationMapper.insert(any(NewApplicationEntity.class))).thenAnswer(invocation -> {
            NewApplicationEntity entity = invocation.getArgument(0);
            entity.id = 57L;
            return 1;
        });
        when(reminderService.get()).thenReturn(reminder(0));
        when(applicationMapper.findById(USER_ID, 57L)).thenReturn(saved);
        when(taskMapper.listPendingByApplicationIds(USER_ID, List.of(57L))).thenReturn(List.of());
        when(taskService.today()).thenReturn(today);

        ApplicationSummary result = service.create(new CreateApplicationRequest("7", "OFFICIAL",
                null, null, null));

        assertNull(result.reportId());
        assertEquals("30", result.resumeVersionId());
        ArgumentCaptor<NewApplicationEntity> captor = ArgumentCaptor.forClass(NewApplicationEntity.class);
        verify(applicationMapper).insert(captor.capture());
        assertNull(captor.getValue().reportId);
        assertEquals(30L, captor.getValue().resumeVersionId);
    }

    @Test
    void createKeepsLatestReportWithoutVersionThenGetsDefaultVersion() {
        LocalDate today = LocalDate.of(2026, 12, 18);
        JobEntity job = job();
        MatchReportEntity latest = report(88L, JOB_ID, null, 66);
        ResumeVersionEntity version = new ResumeVersionEntity();
        version.id = 31L;
        ApplicationEntity saved = application("APPLIED", 1);
        saved.id = 58L;
        saved.jobId = JOB_ID;
        saved.reportId = 88L;
        saved.matchScore = 66;
        saved.resumeVersionId = 31L;

        when(jobMapper.findById(USER_ID, JOB_ID)).thenReturn(job);
        when(applicationMapper.findIdByJob(USER_ID, JOB_ID)).thenReturn(null);
        when(matchReportMapper.findLatestByJob(USER_ID, JOB_ID)).thenReturn(latest);
        when(resumeMapper.findCurrentResume(USER_ID)).thenReturn(null);
        when(resumeMapper.listResumes(USER_ID)).thenReturn(List.of(resume(3L), resume(4L)));
        when(resumeMapper.findDefaultVersion(USER_ID, 3L)).thenReturn(version);
        when(applicationMapper.insert(any(NewApplicationEntity.class))).thenAnswer(invocation -> {
            NewApplicationEntity entity = invocation.getArgument(0);
            entity.id = 58L;
            return 1;
        });
        when(reminderService.get()).thenReturn(reminder(0));
        when(applicationMapper.findById(USER_ID, 58L)).thenReturn(saved);
        when(taskMapper.listPendingByApplicationIds(USER_ID, List.of(58L))).thenReturn(List.of());
        when(taskService.today()).thenReturn(today);

        ApplicationSummary result = service.create(new CreateApplicationRequest("7", null, null,
                null, null));

        assertEquals("88", result.reportId());
        assertEquals(66, result.matchScore());
        assertEquals("31", result.resumeVersionId());
    }

    @Test
    void createWithoutAnyResumeOrReportLeavesVersionNull() {
        LocalDate today = LocalDate.of(2026, 12, 18);
        JobEntity job = job();
        ApplicationEntity saved = application("APPLIED", 1);
        saved.id = 59L;
        saved.jobId = JOB_ID;
        saved.reportId = null;
        saved.matchScore = null;
        saved.resumeVersionId = null;

        when(jobMapper.findById(USER_ID, JOB_ID)).thenReturn(job);
        when(applicationMapper.findIdByJob(USER_ID, JOB_ID)).thenReturn(null);
        when(matchReportMapper.findLatestByJob(USER_ID, JOB_ID)).thenReturn(null);
        when(applicationMapper.insert(any(NewApplicationEntity.class))).thenAnswer(invocation -> {
            NewApplicationEntity entity = invocation.getArgument(0);
            entity.id = 59L;
            return 1;
        });
        when(reminderService.get()).thenReturn(reminder(0));
        when(applicationMapper.findById(USER_ID, 59L)).thenReturn(saved);
        when(taskMapper.listPendingByApplicationIds(USER_ID, List.of(59L))).thenReturn(List.of());
        when(taskService.today()).thenReturn(today);

        ApplicationSummary result = service.create(new CreateApplicationRequest("7", null, null,
                null, null));

        assertNull(result.resumeVersionId());
        assertNull(result.reportId());
        ArgumentCaptor<NewApplicationEntity> captor = ArgumentCaptor.forClass(NewApplicationEntity.class);
        verify(applicationMapper).insert(captor.capture());
        assertNull(captor.getValue().resumeVersionId);
    }

    @Test
    void createRejectsInvalidJobIdChannelAndMissingJob() {
        assertThrows(BizException.class, () -> service.create(
                new CreateApplicationRequest("abc", "BOSS", null, null, null)));
        assertThrows(BizException.class, () -> service.create(
                new CreateApplicationRequest("0", "BOSS", null, null, null)));
        assertThrows(BizException.class, () -> service.create(
                new CreateApplicationRequest("7", "INVALID", null, null, null)));
        when(jobMapper.findById(USER_ID, JOB_ID)).thenReturn(null);
        assertThrows(BizException.class, () -> service.create(
                new CreateApplicationRequest("7", "BOSS", null, null, null)));
    }

    @Test
    void createRejectsDuplicateApplicationAndMapsInsertRace() {
        JobEntity job = job();
        when(jobMapper.findById(USER_ID, JOB_ID)).thenReturn(job);
        when(applicationMapper.findIdByJob(USER_ID, JOB_ID)).thenReturn(12L);
        assertThrows(BizException.class, () -> service.create(
                new CreateApplicationRequest("7", "BOSS", null, null, null)));

        when(applicationMapper.findIdByJob(USER_ID, JOB_ID)).thenReturn(null);
        ResumeVersionEntity version = new ResumeVersionEntity();
        version.id = 20L;
        when(resumeMapper.findActiveVersion(USER_ID, 20L)).thenReturn(version);
        when(applicationMapper.insert(any(NewApplicationEntity.class)))
                .thenThrow(new DuplicateKeyException("dup"));
        assertThrows(BizException.class, () -> service.create(
                new CreateApplicationRequest("7", "BOSS", null, "20", null)));
        verify(applicationMapper, never()).insertEvent(anyLong(), anyLong(), anyInt(), anyString(),
                any(), anyString(), anyString(), any(), any());
    }

    @Test
    void createRejectsInvalidRecoveryAndReportErrors() {
        JobEntity job = job();
        when(jobMapper.findById(USER_ID, JOB_ID)).thenReturn(job);
        when(applicationMapper.findIdByJob(USER_ID, JOB_ID)).thenReturn(null);

        assertThrows(BizException.class, () -> service.create(
                new CreateApplicationRequest("7", "BOSS", null, null, "bad-id")));
        when(matchReportMapper.findById(USER_ID, 88L)).thenReturn(null);
        assertThrows(BizException.class, () -> service.create(
                new CreateApplicationRequest("7", "BOSS", null, null, "88")));

        MatchReportEntity wrongJob = report(88L, 8L, null, 70);
        when(matchReportMapper.findById(USER_ID, 88L)).thenReturn(wrongJob);
        assertThrows(BizException.class, () -> service.create(
                new CreateApplicationRequest("7", "BOSS", null, null, "88")));

        MatchReportEntity deletedVersion = report(88L, JOB_ID, 20L, 70);
        when(matchReportMapper.findById(USER_ID, 88L)).thenReturn(deletedVersion);
        ResumeVersionContext deleted = activeContext();
        deleted.resumeDeletedAt = LocalDateTime.of(2026, 12, 1, 0, 0);
        when(resumeMapper.findVersionContext(USER_ID, 20L)).thenReturn(deleted);
        assertThrows(BizException.class, () -> service.create(
                new CreateApplicationRequest("7", "BOSS", null, null, "88")));

        ResumeVersionEntity selected = new ResumeVersionEntity();
        selected.id = 21L;
        when(resumeMapper.findActiveVersion(USER_ID, 21L)).thenReturn(selected);
        when(resumeMapper.findVersionContext(USER_ID, 20L)).thenReturn(activeContext());
        assertThrows(BizException.class, () -> service.create(
                new CreateApplicationRequest("7", "BOSS", null, "21", "88")));
    }

    @Test
    void createRejectsMissingResumeVersion() {
        assertThrows(BizException.class, () -> service.create(
                new CreateApplicationRequest("7", "BOSS", null, "not-a-number", null)));
        when(resumeMapper.findActiveVersion(USER_ID, 99L)).thenReturn(null);
        JobEntity job = job();
        when(jobMapper.findById(USER_ID, JOB_ID)).thenReturn(job);
        when(applicationMapper.findIdByJob(USER_ID, JOB_ID)).thenReturn(null);
        assertThrows(BizException.class, () -> service.create(
                new CreateApplicationRequest("7", "BOSS", null, "99", null)));
    }

    @Test
    void detailReturnsAggregateAndCanRevertRecentStatusChange() {
        ApplicationEntity row = application("VIEWED", 2);
        row.statusChangedAt = LocalDateTime.of(2026, 12, 16, 0, 0);
        JobEntity job = job();
        ApplicationEventEntity created = event(10L, 1, "CREATED", null, "APPLIED",
                LocalDateTime.of(2026, 12, 10, 0, 0));
        ApplicationEventEntity changed = event(11L, 2, "STATUS_CHANGE", "APPLIED", "VIEWED",
                LocalDateTime.now(ZoneOffset.UTC));
        InterviewEntity interview = new InterviewEntity();
        interview.id = 20L;
        interview.applicationId = APPLICATION_ID;
        interview.round = "TECH1";
        interview.seq = 2;
        interview.scheduledAt = LocalDateTime.of(2026, 12, 18, 2, 0);
        interview.result = "PENDING";
        interview.note = "线上面试";
        ReviewEntity review = new ReviewEntity();
        review.id = 30L;
        review.applicationId = APPLICATION_ID;
        review.round = "TECH1";
        review.rawText = "复盘内容";
        review.createdAt = LocalDateTime.of(2026, 12, 18, 4, 0);

        when(applicationMapper.findById(USER_ID, APPLICATION_ID)).thenReturn(row);
        when(taskMapper.listPendingByApplicationIds(USER_ID, List.of(APPLICATION_ID)))
                .thenReturn(List.of());
        when(taskService.today()).thenReturn(LocalDate.of(2026, 12, 18));
        when(jobMapper.findById(USER_ID, JOB_ID)).thenReturn(job);
        when(applicationMapper.listEvents(USER_ID, APPLICATION_ID))
                .thenReturn(List.of(created, changed));
        when(interviewMapper.listByApplication(USER_ID, APPLICATION_ID))
                .thenReturn(List.of(interview));
        when(reviewMapper.listByApplication(USER_ID, APPLICATION_ID)).thenReturn(List.of(review));

        ApplicationDetailResponse response = service.detail(APPLICATION_ID);

        assertEquals("5", response.application().id());
        assertEquals(2, response.application().daysSinceChange());
        assertEquals("7", response.job().id());
        assertEquals("Acme", response.job().company());
        assertEquals(1, response.interviews().size());
        assertEquals("20", response.interviews().get(0).id());
        assertEquals("TECH1", response.interviews().get(0).round());
        assertEquals("2026-12-18T10:00+08:00", response.interviews().get(0).scheduledAt().toString());
        assertEquals(1, response.reviews().size());
        assertEquals("复盘内容", response.reviews().get(0).rawText());
        assertEquals("11", response.latestEvent().id());
        assertEquals("VIEWED", response.latestEvent().toStatus());
        assertEquals(List.of("ASSESSMENT", "TECH1", "REJECTED", "WITHDRAWN", "NO_RESPONSE"),
                response.allowedTransitions());
        assertTrue(response.canRevert());
    }

    @Test
    void detailHandlesMissingJobAndNonRevertableEvents() {
        ApplicationEntity row = application("APPLIED", 1);
        ApplicationEventEntity created = event(10L, 1, "CREATED", null, "APPLIED",
                LocalDateTime.now(ZoneOffset.UTC));
        ApplicationEventEntity oldChange = event(11L, 2, "STATUS_CHANGE", "APPLIED", "VIEWED",
                LocalDateTime.now(ZoneOffset.UTC).minusMinutes(30));
        ApplicationEventEntity mismatched = event(12L, 3, "STATUS_CHANGE", "VIEWED", "TECH1",
                LocalDateTime.now(ZoneOffset.UTC));

        when(applicationMapper.findById(USER_ID, APPLICATION_ID)).thenReturn(row);
        when(taskMapper.listPendingByApplicationIds(USER_ID, List.of(APPLICATION_ID)))
                .thenReturn(List.of());
        when(taskService.today()).thenReturn(LocalDate.of(2026, 12, 18));
        when(jobMapper.findById(USER_ID, JOB_ID)).thenReturn(null);
        when(interviewMapper.listByApplication(USER_ID, APPLICATION_ID)).thenReturn(List.of());
        when(reviewMapper.listByApplication(USER_ID, APPLICATION_ID)).thenReturn(List.of());
        when(applicationMapper.listEvents(USER_ID, APPLICATION_ID))
                .thenReturn(List.of(created), List.of(oldChange), List.of(mismatched));

        ApplicationDetailResponse first = service.detail(APPLICATION_ID);
        assertNull(first.job());
        assertNotNull(first.latestEvent());
        assertFalse(first.canRevert());
        assertEquals(List.of("VIEWED", "ASSESSMENT", "TECH1", "REJECTED", "WITHDRAWN",
                "NO_RESPONSE"), first.allowedTransitions());

        assertFalse(service.detail(APPLICATION_ID).canRevert());
        assertFalse(service.detail(APPLICATION_ID).canRevert());
    }

    @Test
    void eventsReturnsTimelineAndRejectsMissingApplication() {
        ApplicationEventEntity created = event(10L, 1, "CREATED", null, "APPLIED",
                LocalDateTime.of(2026, 12, 10, 2, 0));
        created.actor = "USER";
        created.note = "创建";
        when(applicationMapper.findById(USER_ID, APPLICATION_ID)).thenReturn(application("APPLIED", 1));
        when(applicationMapper.listEvents(USER_ID, APPLICATION_ID)).thenReturn(List.of(created));

        ApplicationEventListResponse response = service.events(APPLICATION_ID);

        assertEquals(1, response.items().size());
        ApplicationEventVO item = response.items().get(0);
        assertEquals("10", item.id());
        assertEquals(1, item.seq());
        assertEquals("CREATED", item.eventType());
        assertNull(item.fromStatus());
        assertEquals("APPLIED", item.toStatus());
        assertEquals("USER", item.actor());
        assertEquals("创建", item.note());
        assertEquals("2026-12-10T10:00+08:00", item.occurredAt().toString());

        when(applicationMapper.findById(USER_ID, APPLICATION_ID)).thenReturn(null);
        assertThrows(BizException.class, () -> service.events(APPLICATION_ID));
    }

    @Test
    void updateStatusRejectsBlankStatusMissingApplicationAndNullVersion() {
        assertThrows(BizException.class, () -> service.updateStatus(APPLICATION_ID,
                new ApplicationStatusUpdateRequest(null, 1, null)));

        when(applicationMapper.findById(USER_ID, APPLICATION_ID)).thenReturn(null);
        assertThrows(BizException.class, () -> service.updateStatus(APPLICATION_ID,
                new ApplicationStatusUpdateRequest("VIEWED", 1, null)));

        when(applicationMapper.findById(USER_ID, APPLICATION_ID)).thenReturn(application("APPLIED", 1));
        assertThrows(BizException.class, () -> service.updateStatus(APPLICATION_ID,
                new ApplicationStatusUpdateRequest("VIEWED", null, null)));
    }

    @Test
    void updateStatusFinalStatusCancelsAllPendingTasks() {
        when(applicationMapper.findById(USER_ID, APPLICATION_ID)).thenReturn(application("APPLIED", 1));
        when(applicationMapper.updateStatus(eq(USER_ID), eq(APPLICATION_ID), eq("APPLIED"),
                eq("REJECTED"), eq(1), any(LocalDateTime.class))).thenReturn(1);
        when(applicationMapper.maxSeq(USER_ID, APPLICATION_ID)).thenReturn(2);
        ApplicationEventEntity statusEvent = event(12L, 3, "STATUS_CHANGE", "APPLIED", "REJECTED",
                LocalDateTime.now(ZoneOffset.UTC));
        when(applicationMapper.listEvents(USER_ID, APPLICATION_ID)).thenReturn(List.of(statusEvent));

        ApplicationStatusUpdateResponse response = service.updateStatus(APPLICATION_ID,
                new ApplicationStatusUpdateRequest("rejected", 1, " 不匹配 "));

        assertEquals("REJECTED", response.currentStatus());
        assertEquals(2, response.version());
        assertEquals("12", response.event().id());
        verify(applicationMapper).insertEvent(eq(APPLICATION_ID), eq(USER_ID), eq(3),
                eq("STATUS_CHANGE"), eq("APPLIED"), eq("REJECTED"), eq("USER"), eq("不匹配"),
                any(LocalDateTime.class));
        verify(applicationMapper).cancelPendingByApplication(USER_ID, APPLICATION_ID);
        verify(applicationMapper, never()).cancelSilenceTask(anyLong(), anyLong());
    }

    @Test
    void updateStatusRetriesDuplicateSequenceAndHandlesEmptyEventList() {
        when(applicationMapper.findById(USER_ID, APPLICATION_ID)).thenReturn(application("APPLIED", 1));
        when(applicationMapper.updateStatus(eq(USER_ID), eq(APPLICATION_ID), eq("APPLIED"),
                eq("VIEWED"), eq(1), any(LocalDateTime.class))).thenReturn(1);
        when(applicationMapper.maxSeq(USER_ID, APPLICATION_ID)).thenReturn(1, 2);
        when(applicationMapper.insertEvent(eq(APPLICATION_ID), eq(USER_ID), anyInt(),
                eq("STATUS_CHANGE"), eq("APPLIED"), eq("VIEWED"), eq("USER"), isNull(),
                any(LocalDateTime.class)))
                .thenThrow(new DuplicateKeyException("dup"))
                .thenReturn(1);
        when(applicationMapper.listEvents(USER_ID, APPLICATION_ID)).thenReturn(List.of());

        ApplicationStatusUpdateResponse response = service.updateStatus(APPLICATION_ID,
                new ApplicationStatusUpdateRequest("VIEWED", 1, null));

        assertEquals("VIEWED", response.currentStatus());
        assertNull(response.event());
        verify(applicationMapper, times(2)).insertEvent(eq(APPLICATION_ID), eq(USER_ID), anyInt(),
                eq("STATUS_CHANGE"), eq("APPLIED"), eq("VIEWED"), eq("USER"), isNull(),
                any(LocalDateTime.class));
        verify(applicationMapper).cancelSilenceTask(USER_ID, APPLICATION_ID);
    }

    @Test
    void updateStatusFailsAfterThreeDuplicateSequences() {
        when(applicationMapper.findById(USER_ID, APPLICATION_ID)).thenReturn(application("APPLIED", 1));
        when(applicationMapper.updateStatus(eq(USER_ID), eq(APPLICATION_ID), eq("APPLIED"),
                eq("VIEWED"), eq(1), any(LocalDateTime.class))).thenReturn(1);
        when(applicationMapper.maxSeq(USER_ID, APPLICATION_ID)).thenReturn(1, 2, 3);
        when(applicationMapper.insertEvent(eq(APPLICATION_ID), eq(USER_ID), anyInt(),
                eq("STATUS_CHANGE"), eq("APPLIED"), eq("VIEWED"), eq("USER"), isNull(),
                any(LocalDateTime.class))).thenThrow(new DuplicateKeyException("dup"));

        assertThrows(DuplicateKeyException.class, () -> service.updateStatus(APPLICATION_ID,
                new ApplicationStatusUpdateRequest("VIEWED", 1, null)));
        verify(applicationMapper, times(3)).insertEvent(eq(APPLICATION_ID), eq(USER_ID), anyInt(),
                eq("STATUS_CHANGE"), eq("APPLIED"), eq("VIEWED"), eq("USER"), isNull(),
                any(LocalDateTime.class));
    }

    @Test
    void updateStatusVersionConflictWhenMapperUpdateReturnsZero() {
        when(applicationMapper.findById(USER_ID, APPLICATION_ID)).thenReturn(application("APPLIED", 1));
        when(applicationMapper.updateStatus(eq(USER_ID), eq(APPLICATION_ID), eq("APPLIED"),
                eq("VIEWED"), eq(1), any(LocalDateTime.class))).thenReturn(0);

        assertThrows(BizException.class, () -> service.updateStatus(APPLICATION_ID,
                new ApplicationStatusUpdateRequest("VIEWED", 1, null)));
        verify(applicationMapper, never()).insertEvent(anyLong(), anyLong(), anyInt(), anyString(),
                any(), anyString(), anyString(), any(), any());
    }

    @Test
    void revertAppendsReverseEventAndUpdatesStatus() {
        ApplicationEntity row = application("VIEWED", 2);
        ApplicationEventEntity changed = event(11L, 2, "STATUS_CHANGE", "APPLIED", "VIEWED",
                LocalDateTime.now(ZoneOffset.UTC));
        ApplicationEventEntity reverted = event(12L, 3, "REVERT", "VIEWED", "APPLIED",
                LocalDateTime.now(ZoneOffset.UTC));
        when(applicationMapper.findById(USER_ID, APPLICATION_ID)).thenReturn(row);
        when(applicationMapper.listEvents(USER_ID, APPLICATION_ID))
                .thenReturn(List.of(changed), List.of(changed, reverted));
        when(applicationMapper.updateStatus(eq(USER_ID), eq(APPLICATION_ID), eq("VIEWED"),
                eq("APPLIED"), eq(2), any(LocalDateTime.class))).thenReturn(1);
        when(applicationMapper.maxSeq(USER_ID, APPLICATION_ID)).thenReturn(3);

        ApplicationStatusUpdateResponse response = service.revert(APPLICATION_ID,
                new ApplicationRevertRequest(2));

        assertEquals("APPLIED", response.currentStatus());
        assertEquals(3, response.version());
        assertEquals("12", response.event().id());
        verify(applicationMapper).insertEvent(eq(APPLICATION_ID), eq(USER_ID), eq(4), eq("REVERT"),
                eq("VIEWED"), eq("APPLIED"), eq("USER"), eq("撤销最近一次状态变更"),
                any(LocalDateTime.class));
    }

    @Test
    void revertRejectsMissingApplicationAndVersionConflicts() {
        when(applicationMapper.findById(USER_ID, APPLICATION_ID)).thenReturn(null);
        assertThrows(BizException.class, () -> service.revert(APPLICATION_ID,
                new ApplicationRevertRequest(1)));

        when(applicationMapper.findById(USER_ID, APPLICATION_ID)).thenReturn(application("VIEWED", 2));
        assertThrows(BizException.class, () -> service.revert(APPLICATION_ID,
                new ApplicationRevertRequest(null)));
        assertThrows(BizException.class, () -> service.revert(APPLICATION_ID,
                new ApplicationRevertRequest(1)));
    }

    @Test
    void revertRejectsInvalidLastEvents() {
        ApplicationEntity row = application("VIEWED", 2);
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        ApplicationEventEntity notStatus = event(11L, 2, "WITHDRAWN", "APPLIED", "VIEWED", now);
        ApplicationEventEntity missingFrom = event(12L, 3, "STATUS_CHANGE", null, "VIEWED", now);
        ApplicationEventEntity statusMismatch = event(13L, 4, "STATUS_CHANGE", "APPLIED", "TECH1", now);
        ApplicationEventEntity old = event(14L, 5, "STATUS_CHANGE", "APPLIED", "VIEWED",
                now.minusMinutes(11));
        ApplicationEventEntity missingTime = event(15L, 6, "STATUS_CHANGE", "APPLIED", "VIEWED", null);

        when(applicationMapper.findById(USER_ID, APPLICATION_ID)).thenReturn(row);
        when(applicationMapper.listEvents(USER_ID, APPLICATION_ID))
                .thenReturn(List.of(notStatus), List.of(missingFrom), List.of(statusMismatch),
                        List.of(old), List.of(missingTime));

        for (int i = 0; i < 5; i++) {
            assertThrows(BizException.class, () -> service.revert(APPLICATION_ID,
                    new ApplicationRevertRequest(2)));
        }
        verify(applicationMapper, never()).updateStatus(anyLong(), anyLong(), anyString(),
                anyString(), anyInt(), any());
        verify(applicationMapper, never()).insertEvent(anyLong(), anyLong(), anyInt(), anyString(),
                any(), anyString(), anyString(), any(), any());
    }

    @Test
    void revertVersionConflictWhenUpdateReturnsZero() {
        when(applicationMapper.findById(USER_ID, APPLICATION_ID)).thenReturn(application("VIEWED", 2));
        ApplicationEventEntity changed = event(11L, 2, "STATUS_CHANGE", "APPLIED", "VIEWED",
                LocalDateTime.now(ZoneOffset.UTC));
        when(applicationMapper.listEvents(USER_ID, APPLICATION_ID)).thenReturn(List.of(changed));
        when(applicationMapper.updateStatus(eq(USER_ID), eq(APPLICATION_ID), eq("VIEWED"),
                eq("APPLIED"), eq(2), any(LocalDateTime.class))).thenReturn(0);

        assertThrows(BizException.class, () -> service.revert(APPLICATION_ID,
                new ApplicationRevertRequest(2)));
        verify(applicationMapper, never()).maxSeq(anyLong(), anyLong());
    }

    @Test
    void withdrawUsesReasonWhenNoteIsBlank() {
        ApplicationEntity row = application("APPLIED", 3);
        ApplicationEventEntity withdrawn = event(20L, 4, "WITHDRAWN", "APPLIED", "WITHDRAWN",
                LocalDateTime.now(ZoneOffset.UTC));
        when(applicationMapper.findById(USER_ID, APPLICATION_ID)).thenReturn(row);
        when(applicationMapper.withdraw(eq(USER_ID), eq(APPLICATION_ID), eq("APPLIED"), eq(3),
                eq("有更好机会"), any(LocalDateTime.class))).thenReturn(1);
        when(applicationMapper.maxSeq(USER_ID, APPLICATION_ID)).thenReturn(3);
        when(applicationMapper.listEvents(USER_ID, APPLICATION_ID)).thenReturn(List.of(withdrawn));

        ApplicationStatusUpdateResponse response = service.withdraw(APPLICATION_ID,
                new ApplicationWithdrawRequest(3, " 有更好机会 ", "   "));

        assertEquals("WITHDRAWN", response.currentStatus());
        assertEquals(4, response.version());
        assertEquals("20", response.event().id());
        verify(applicationMapper).insertEvent(eq(APPLICATION_ID), eq(USER_ID), eq(4),
                eq("WITHDRAWN"), eq("APPLIED"), eq("WITHDRAWN"), eq("USER"), eq("有更好机会"),
                any(LocalDateTime.class));
        verify(applicationMapper).cancelPendingByApplication(USER_ID, APPLICATION_ID);
    }

    @Test
    void withdrawPrefersNoteWhenProvided() {
        ApplicationEntity row = application("VIEWED", 2);
        ApplicationEventEntity withdrawn = event(21L, 3, "WITHDRAWN", "VIEWED", "WITHDRAWN",
                LocalDateTime.now(ZoneOffset.UTC));
        when(applicationMapper.findById(USER_ID, APPLICATION_ID)).thenReturn(row);
        when(applicationMapper.withdraw(eq(USER_ID), eq(APPLICATION_ID), eq("VIEWED"), eq(2),
                isNull(), any(LocalDateTime.class))).thenReturn(1);
        when(applicationMapper.maxSeq(USER_ID, APPLICATION_ID)).thenReturn(2);
        when(applicationMapper.listEvents(USER_ID, APPLICATION_ID)).thenReturn(List.of(withdrawn));

        service.withdraw(APPLICATION_ID, new ApplicationWithdrawRequest(2, "  ", "详细原因"));

        verify(applicationMapper).insertEvent(eq(APPLICATION_ID), eq(USER_ID), eq(3),
                eq("WITHDRAWN"), eq("VIEWED"), eq("WITHDRAWN"), eq("USER"), eq("详细原因"),
                any(LocalDateTime.class));
    }

    @Test
    void withdrawRejectsMissingVersionMismatchNonWithdrawableAndRace() {
        when(applicationMapper.findById(USER_ID, APPLICATION_ID)).thenReturn(null);
        assertThrows(BizException.class, () -> service.withdraw(APPLICATION_ID,
                new ApplicationWithdrawRequest(3, null, null)));

        when(applicationMapper.findById(USER_ID, APPLICATION_ID)).thenReturn(application("APPLIED", 3));
        assertThrows(BizException.class, () -> service.withdraw(APPLICATION_ID,
                new ApplicationWithdrawRequest(null, null, null)));
        assertThrows(BizException.class, () -> service.withdraw(APPLICATION_ID,
                new ApplicationWithdrawRequest(2, null, null)));

        when(applicationMapper.findById(USER_ID, APPLICATION_ID)).thenReturn(application("OFFER", 3));
        assertThrows(BizException.class, () -> service.withdraw(APPLICATION_ID,
                new ApplicationWithdrawRequest(3, null, null)));

        when(applicationMapper.findById(USER_ID, APPLICATION_ID)).thenReturn(application("APPLIED", 3));
        when(applicationMapper.withdraw(eq(USER_ID), eq(APPLICATION_ID), eq("APPLIED"), eq(3),
                isNull(), any(LocalDateTime.class))).thenReturn(0);
        assertThrows(BizException.class, () -> service.withdraw(APPLICATION_ID,
                new ApplicationWithdrawRequest(3, null, null)));
        verify(applicationMapper, never()).insertEvent(anyLong(), anyLong(), anyInt(), anyString(),
                any(), anyString(), anyString(), any(), any());
    }

    @Test
    void withdrawForJobNoopsWhenMissingOrAlreadyWithdrawn() {
        ApplicationEntity withdrawn = application("WITHDRAWN", 4);
        when(applicationMapper.findIdByJob(USER_ID, JOB_ID)).thenReturn(null, 5L, 5L);
        when(applicationMapper.findById(USER_ID, APPLICATION_ID)).thenReturn(null, withdrawn);

        service.withdrawForJob(JOB_ID, "r", "n");
        service.withdrawForJob(JOB_ID, "r", "n");
        service.withdrawForJob(JOB_ID, "r", "n");

        verify(applicationMapper, never()).withdraw(anyLong(), anyLong(), anyString(), anyInt(),
                any(), any());
    }

    @Test
    void withdrawForJobDelegatesToWithdraw() {
        ApplicationEntity row = application("APPLIED", 3);
        ApplicationEventEntity withdrawn = event(20L, 4, "WITHDRAWN", "APPLIED", "WITHDRAWN",
                LocalDateTime.now(ZoneOffset.UTC));
        when(applicationMapper.findIdByJob(USER_ID, JOB_ID)).thenReturn(APPLICATION_ID);
        when(applicationMapper.findById(USER_ID, APPLICATION_ID)).thenReturn(row);
        when(applicationMapper.withdraw(eq(USER_ID), eq(APPLICATION_ID), eq("APPLIED"), eq(3),
                eq("reason"), any(LocalDateTime.class))).thenReturn(1);
        when(applicationMapper.maxSeq(USER_ID, APPLICATION_ID)).thenReturn(3);
        when(applicationMapper.listEvents(USER_ID, APPLICATION_ID)).thenReturn(List.of(withdrawn));

        service.withdrawForJob(JOB_ID, " reason ", "note");

        verify(applicationMapper).insertEvent(eq(APPLICATION_ID), eq(USER_ID), eq(4),
                eq("WITHDRAWN"), eq("APPLIED"), eq("WITHDRAWN"), eq("USER"), eq("note"),
                any(LocalDateTime.class));
        verify(applicationMapper).cancelPendingByApplication(USER_ID, APPLICATION_ID);
    }

    @Test
    void statusForJobHandlesMissingAndFoundApplications() {
        ApplicationEntity row = application("APPLIED", 1);
        when(applicationMapper.findIdByJob(USER_ID, JOB_ID)).thenReturn(null, 5L, 5L);
        when(applicationMapper.findById(USER_ID, APPLICATION_ID)).thenReturn(null, row);

        assertNull(service.statusForJob(USER_ID, JOB_ID));
        assertNull(service.statusForJob(USER_ID, JOB_ID));
        assertEquals("APPLIED", service.statusForJob(USER_ID, JOB_ID));
    }

    @Test
    void reopenForJobReturnsFalseWhenNoApplicationExists() {
        when(applicationMapper.findIdByJob(USER_ID, JOB_ID)).thenReturn(null, 5L);
        when(applicationMapper.findById(USER_ID, APPLICATION_ID)).thenReturn(null);

        assertFalse(service.reopenForJob(JOB_ID, null));
        assertFalse(service.reopenForJob(JOB_ID, null));
        verify(applicationMapper, never()).reopen(anyLong(), anyLong(), any());
    }

    @Test
    void reopenForJobReopensWithdrawnAndRefreshesReminders() {
        ApplicationEntity withdrawn = application("WITHDRAWN", 4);
        when(applicationMapper.findIdByJob(USER_ID, JOB_ID)).thenReturn(APPLICATION_ID);
        when(applicationMapper.findById(USER_ID, APPLICATION_ID)).thenReturn(withdrawn);
        when(applicationMapper.reopen(eq(USER_ID), eq(APPLICATION_ID), any(LocalDateTime.class)))
                .thenReturn(1);
        when(applicationMapper.maxSeq(USER_ID, APPLICATION_ID)).thenReturn(4);

        assertTrue(service.reopenForJob(JOB_ID, "  重新考虑 "));

        verify(applicationMapper).insertEvent(eq(APPLICATION_ID), eq(USER_ID), eq(5),
                eq("STATUS_CHANGE"), eq("WITHDRAWN"), eq("APPLIED"), eq("USER"), eq("重新考虑"),
                any(LocalDateTime.class));
        verify(reminderService).refreshForUser(USER_ID);
    }

    @Test
    void reopenForJobReturnsTrueForOtherWithdrawableStatus() {
        when(applicationMapper.findIdByJob(USER_ID, JOB_ID)).thenReturn(APPLICATION_ID);
        when(applicationMapper.findById(USER_ID, APPLICATION_ID)).thenReturn(application("VIEWED", 2));

        assertTrue(service.reopenForJob(JOB_ID, null));
        verify(applicationMapper, never()).reopen(anyLong(), anyLong(), any());
        verify(reminderService, never()).refreshForUser(anyLong());
    }

    @Test
    void reopenForJobRejectsEndedApplicationAndConflict() {
        when(applicationMapper.findIdByJob(USER_ID, JOB_ID)).thenReturn(APPLICATION_ID);
        when(applicationMapper.findById(USER_ID, APPLICATION_ID)).thenReturn(application("OFFER", 4));
        assertThrows(BizException.class, () -> service.reopenForJob(JOB_ID, null));

        ApplicationEntity withdrawn = application("WITHDRAWN", 4);
        when(applicationMapper.findById(USER_ID, APPLICATION_ID)).thenReturn(withdrawn);
        when(applicationMapper.reopen(eq(USER_ID), eq(APPLICATION_ID), any(LocalDateTime.class)))
                .thenReturn(0);
        assertThrows(BizException.class, () -> service.reopenForJob(JOB_ID, null));
        verify(applicationMapper, never()).insertEvent(anyLong(), anyLong(), anyInt(), anyString(),
                any(), anyString(), anyString(), any(), any());
        verify(reminderService, never()).refreshForUser(anyLong());
    }

    @Test
    void createFailsWhenInsertedApplicationCannotBeReloaded() {
        JobEntity job = job();
        ResumeVersionEntity version = new ResumeVersionEntity();
        version.id = 20L;
        when(jobMapper.findById(USER_ID, JOB_ID)).thenReturn(job);
        when(applicationMapper.findIdByJob(USER_ID, JOB_ID)).thenReturn(null);
        when(resumeMapper.findActiveVersion(USER_ID, 20L)).thenReturn(version);
        when(applicationMapper.insert(any(NewApplicationEntity.class))).thenAnswer(invocation -> {
            NewApplicationEntity entity = invocation.getArgument(0);
            entity.id = 77L;
            return 1;
        });
        when(reminderService.get()).thenReturn(reminder(0));
        when(applicationMapper.findById(USER_ID, 77L)).thenReturn(null);

        assertThrows(BizException.class, () -> service.create(
                new CreateApplicationRequest("7", "BOSS", null, "20", null)));
    }

    private static ApplicationEntity application(String status, int version) {
        ApplicationEntity application = new ApplicationEntity();
        application.id = APPLICATION_ID;
        application.userId = USER_ID;
        application.jobId = JOB_ID;
        application.applicationChannel = "BOSS";
        application.company = "Acme";
        application.title = "后端开发";
        application.city = "上海";
        application.currentStatus = status;
        application.version = version;
        application.appliedAt = LocalDateTime.of(2026, 12, 10, 2, 0);
        application.statusChangedAt = LocalDateTime.of(2026, 12, 16, 0, 0);
        application.matchScore = 80;
        application.reportId = 88L;
        application.resumeId = 3L;
        application.resumeName = "主简历";
        application.resumeVersionId = 20L;
        application.resumeVersionName = "v1";
        return application;
    }

    private static ApplicationEventEntity event(long id, int seq, String type, String from,
            String to, LocalDateTime occurredAt) {
        ApplicationEventEntity event = new ApplicationEventEntity();
        event.id = id;
        event.applicationId = APPLICATION_ID;
        event.userId = USER_ID;
        event.seq = seq;
        event.eventType = type;
        event.fromStatus = from;
        event.toStatus = to;
        event.actor = "USER";
        event.occurredAt = occurredAt;
        return event;
    }

    private static JobEntity job() {
        JobEntity job = new JobEntity();
        job.id = JOB_ID;
        job.userId = USER_ID;
        job.company = "Acme";
        job.title = "后端开发";
        job.city = "上海";
        job.decision = "STASHED";
        job.parseStatus = "PARSED";
        job.version = 1;
        return job;
    }

    private static MatchReportEntity report(long id, Long jobId, Long resumeVersionId, int score) {
        MatchReportEntity report = new MatchReportEntity();
        report.id = id;
        report.userId = USER_ID;
        report.jobId = jobId;
        report.resumeVersionId = resumeVersionId;
        report.score = score;
        return report;
    }

    private static ReminderSettingsVO reminder(int silentDays) {
        return new ReminderSettingsVO(24, silentDays, 7, 24, 9, 50,
                new ReminderSettingsVO.Quiet(22, 8), true, true, null);
    }

    private static ResumeEntity resume(long id) {
        ResumeEntity resume = new ResumeEntity();
        resume.id = id;
        resume.userId = USER_ID;
        resume.name = "简历" + id;
        resume.isCurrent = id == 3L;
        return resume;
    }

    private static ResumeVersionContext activeContext() {
        ResumeVersionContext context = new ResumeVersionContext();
        context.versionId = 20L;
        context.resumeId = 3L;
        context.versionName = "v1";
        context.resumeName = "主简历";
        return context;
    }
}
