package com.offerdesk.module.user.task.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.offerdesk.module.user.task.domain.entity.ReminderSettingsEntity;
import com.offerdesk.module.user.task.mapper.ReminderMapper;
import com.offerdesk.module.user.task.mapper.TaskMapper;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DuplicateKeyException;

@ExtendWith(MockitoExtension.class)
class ReminderEngineTest {

    @Mock
    private ReminderMapper reminderMapper;
    @Mock
    private TaskMapper taskMapper;

    private ReminderEngine engine;

    @BeforeEach
    void setUp() {
        engine = new ReminderEngine(reminderMapper, taskMapper);
        lenient().when(taskMapper.insertTask(eq(9L), nullable(Long.class), nullable(Long.class),
                anyString(), any(LocalDateTime.class), anyString())).thenReturn(1);
        lenient().when(taskMapper.insertTask(eq(8L), nullable(Long.class), nullable(Long.class),
                anyString(), any(LocalDateTime.class), anyString())).thenReturn(1);
    }

    @Test
    void runAllAndRunForUserHandleMissingOrInvalidSettings() {
        when(reminderMapper.listActiveUserSettings()).thenReturn(List.of());
        when(reminderMapper.findActiveUserSettings(9L)).thenReturn(null);

        assertEquals(0, engine.runAll());
        assertEquals(0, engine.runForUser(9L));

        ReminderSettingsEntity noUser = settings(null);
        when(reminderMapper.findActiveUserSettings(9L)).thenReturn(noUser);
        assertEquals(0, engine.runForUser(9L));
    }

    @Test
    void deadlineRemindersClampSkipDuplicatesReactivateCanceledAndIgnoreDuplicateKey() {
        ReminderSettingsEntity settings = settings(9L);
        settings.deadlineHours = 48;
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        Map<String, Object> validPast = new HashMap<>();
        validPast.put("job_id", 10L);
        validPast.put("plan_deadline", now.plusHours(10));
        Map<String, Object> pendingExisting = Map.of(
                "job_id", 11L, "plan_deadline", Timestamp.valueOf(now.plusHours(100)));
        Map<String, Object> canceledExisting = Map.of(
                "job_id", "12", "plan_deadline", now.plusHours(50).atOffset(ZoneOffset.UTC));
        Map<String, Object> missingJob = Map.of("plan_deadline", now.plusHours(5));
        Map<String, Object> duplicateKey = Map.of(
                "job_id", 14L, "plan_deadline", now.plusHours(60));
        when(reminderMapper.findActiveUserSettings(9L)).thenReturn(settings);
        when(reminderMapper.listDeadlineJobs(eq(9L), any(), any()))
                .thenReturn(List.of(validPast, pendingExisting, missingJob, canceledExisting, duplicateKey));
        lenient().when(taskMapper.countPendingByJob(9L, 11L, "DEADLINE")).thenReturn(1);
        when(taskMapper.findStatusByKey(eq(9L), anyString()))
                .thenReturn(null, "CANCELED", null);
        when(taskMapper.reactivateCanceled(eq(9L), anyString(), any(LocalDateTime.class))).thenReturn(1);
        when(taskMapper.insertTask(eq(9L), nullable(Long.class), nullable(Long.class),
                anyString(), any(LocalDateTime.class), anyString()))
                .thenReturn(1)
                .thenThrow(new DuplicateKeyException("dup"));

        int created = engine.runForUser(9L);

        assertEquals(2, created);
        verify(taskMapper, never()).insertTask(eq(9L), any(), eq(11L), anyString(), any(), anyString());
        verify(taskMapper).reactivateCanceled(eq(9L), anyString(), any(LocalDateTime.class));
        ArgumentCaptor<String> keys = ArgumentCaptor.forClass(String.class);
        verify(taskMapper, org.mockito.Mockito.times(3)).findStatusByKey(eq(9L), keys.capture());
        assertTrue(keys.getAllValues().stream().allMatch(key -> key.contains(":JOB:")));
    }

    @Test
    void silentRemindersHandlePendingAndInvalidRows() {
        ReminderSettingsEntity settings = settings(9L);
        settings.silentDays = 7;
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        Map<String, Object> valid = Map.of(
                "application_id", 20L,
                "job_id", 10L,
                "changed_at", Timestamp.valueOf(now.minusDays(10)));
        Map<String, Object> missing = Map.of("application_id", 21L);
        Map<String, Object> pending = Map.of(
                "application_id", 22L, "job_id", 12L, "changed_at", now.minusDays(9));
        when(reminderMapper.findActiveUserSettings(9L)).thenReturn(settings);
        when(reminderMapper.listSilentApplications(eq(9L), any())).thenReturn(List.of(valid, missing, pending));
        lenient().when(taskMapper.countPendingByApplication(9L, 22L, "SILENT_7D")).thenReturn(1);
        when(taskMapper.findStatusByKey(eq(9L), anyString())).thenReturn(null);

        int created = engine.runForUser(9L);

        assertEquals(1, created);
        verify(taskMapper).insertTask(eq(9L), eq(20L), eq(10L), eq("SILENT_7D"),
                any(LocalDateTime.class), anyString());
    }

    @Test
    void noResponseRemindersInsertTaskForEligibleApplication() {
        ReminderSettingsEntity settings = settings(9L);
        settings.noResponseDays = 5;
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        Map<String, Object> valid = Map.of(
                "application_id", 30L,
                "job_id", 13L,
                "applied_at", now.minusDays(6).atOffset(ZoneOffset.UTC));
        Map<String, Object> pending = Map.of(
                "application_id", 31L, "job_id", 14L, "applied_at", now.minusDays(6));
        when(reminderMapper.findActiveUserSettings(9L)).thenReturn(settings);
        when(reminderMapper.listNoResponseApplications(eq(9L), any())).thenReturn(List.of(valid, pending));
        lenient().when(taskMapper.countPendingByApplication(9L, 31L, "NO_RESPONSE")).thenReturn(1);
        when(taskMapper.findStatusByKey(eq(9L), anyString())).thenReturn(null);

        int created = engine.runForUser(9L);

        assertEquals(1, created);
        verify(taskMapper).insertTask(eq(9L), eq(30L), eq(13L), eq("NO_RESPONSE"),
                any(LocalDateTime.class), anyString());
    }

    @Test
    void thanksRemindersSkipIncompleteRowsAndReactivateCanceled() {
        ReminderSettingsEntity settings = settings(9L);
        settings.thanksHours = 24;
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        Map<String, Object> valid = Map.of(
                "interview_id", 40L,
                "application_id", 41L,
                "job_id", 10L,
                "completed_at", Timestamp.valueOf(now.minusHours(30)));
        Map<String, Object> invalid = Map.of("interview_id", 42L, "application_id", 43L);
        when(reminderMapper.findActiveUserSettings(9L)).thenReturn(settings);
        when(reminderMapper.listThanksInterviews(eq(9L), any())).thenReturn(List.of(valid, invalid));
        when(taskMapper.findStatusByKey(eq(9L), anyString())).thenReturn("CANCELED");
        when(taskMapper.reactivateCanceled(eq(9L), anyString(), any(LocalDateTime.class))).thenReturn(1);

        int created = engine.runForUser(9L);

        assertEquals(1, created);
        verify(taskMapper).reactivateCanceled(eq(9L), anyString(), any(LocalDateTime.class));
    }

    @Test
    void runAllSumsTasksAcrossUsers() {
        ReminderSettingsEntity first = settings(9L);
        first.deadlineHours = 0;
        first.silentDays = 0;
        first.noResponseDays = 5;
        first.thanksHours = 0;
        ReminderSettingsEntity second = settings(8L);
        second.deadlineHours = 1;
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        when(reminderMapper.listActiveUserSettings()).thenReturn(List.of(first, second));
        when(reminderMapper.listNoResponseApplications(eq(9L), any())).thenReturn(List.of(
                Map.of("application_id", 50L, "job_id", 10L, "applied_at", now.minusDays(8))));
        when(reminderMapper.listDeadlineJobs(eq(8L), any(), any())).thenReturn(List.of(
                Map.of("job_id", 11L, "plan_deadline", now.plusHours(2))));
        lenient().when(taskMapper.findStatusByKey(anyLong(), anyString())).thenReturn(null);

        int created = engine.runAll();

        assertEquals(2, created);
        verify(taskMapper).insertTask(eq(8L), nullable(Long.class), eq(11L), eq("DEADLINE"),
                any(LocalDateTime.class), anyString());
    }

    private static ReminderSettingsEntity settings(Long userId) {
        ReminderSettingsEntity settings = new ReminderSettingsEntity();
        settings.userId = userId;
        settings.deadlineHours = 0;
        settings.silentDays = 0;
        settings.noResponseDays = 0;
        settings.thanksHours = 0;
        return settings;
    }
}
