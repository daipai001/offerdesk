package com.offerdesk.module.user.export.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.offerdesk.common.api.BizException;
import com.offerdesk.common.ratelimit.RateLimitService;
import com.offerdesk.common.storage.FileStorage;
import com.offerdesk.common.web.RequestContext;
import com.offerdesk.module.user.export.domain.dto.ExportRequest;
import com.offerdesk.module.user.export.domain.entity.ExportTaskEntity;
import com.offerdesk.module.user.export.event.ExportRequestedEvent;
import com.offerdesk.module.user.export.mapper.ExportMapper;
import com.offerdesk.module.user.export.domain.vo.ExportTaskVO;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.Test;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.Mock;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.task.TaskRejectedException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import com.offerdesk.module.user.export.domain.vo.ExportFile;
import com.offerdesk.module.user.export.service.impl.ExportServiceImpl;

@ExtendWith(MockitoExtension.class)
class ExportServiceTest {

    @Mock
    private ExportMapper exportMapper;
    @Mock
    private RateLimitService rateLimitService;
    @Mock
    private ApplicationEventPublisher eventPublisher;
    @Mock
    private FileStorage exportStorage;
    @Mock
    private com.offerdesk.module.user.account.service.AccountWriteGuard accountWriteGuard;

    private ExportServiceImpl exportService;

    @BeforeEach
    void setUp() {
        exportService = new ExportServiceImpl(exportMapper, new ObjectMapper(), rateLimitService,
                eventPublisher, exportStorage, accountWriteGuard);
        RequestContext.setUserId(9L);
    }

    @AfterEach
    void tearDown() {
        RequestContext.clear();
    }

    @Test
    void createReturnsRunningTaskAndPublishesAsyncEvent() {
        doAnswer(invocation -> {
            ExportTaskEntity task = invocation.getArgument(0);
            task.id = 42L;
            return 1;
        }).when(exportMapper).insertTask(any(ExportTaskEntity.class));
        ExportTaskEntity persisted = runningTask();
        when(exportMapper.findById(9L, 42L)).thenReturn(persisted);

        ExportTaskVO result = exportService.create(new ExportRequest("ALL", "JSON"));

        assertEquals("RUNNING", result.status());
        assertNull(result.downloadUrl());
        verify(eventPublisher).publishEvent(any(ExportRequestedEvent.class));
    }

    @Test
    void createMarksTaskFailedWhenExecutorRejects() {
        doAnswer(invocation -> {
            ExportTaskEntity task = invocation.getArgument(0);
            task.id = 43L;
            return 1;
        }).when(exportMapper).insertTask(any(ExportTaskEntity.class));
        doThrow(new TaskRejectedException("full")).when(eventPublisher)
                .publishEvent(any(ExportRequestedEvent.class));

        assertThrows(BizException.class, () -> exportService.create(new ExportRequest("ALL", "JSON")));
        verify(exportMapper).updateTask(any(ExportTaskEntity.class));
    }

    @Test
    void generateFailsWhenAccountExceedsExportRowLimit() {
        ExportTaskEntity task = runningTask();
        when(exportMapper.findById(9L, 42L)).thenReturn(task);
        when(accountWriteGuard.exists(9L)).thenReturn(true);
        when(exportMapper.countExportRows(9L)).thenReturn(50_001L);

        exportService.generate(9L, 42L, "ALL", "CSV");

        verify(exportMapper).updateTask(any(ExportTaskEntity.class));
        assertEquals("FAILED", task.status);
        assertEquals("IllegalStateException", task.errorType);
        verify(exportStorage, org.mockito.Mockito.never()).put(any(), any(), anyLong(), any());
    }

    @Test
    void downloadReadsResourceFromConfiguredStorage() {
        ExportTaskEntity task = runningTask();
        task.status = "DONE";
        task.format = "JSON";
        task.fileKey = "9/42.json";
        task.expiresAt = LocalDateTime.now(ZoneOffset.UTC).plusHours(1);
        ByteArrayResource resource = new ByteArrayResource("data".getBytes(StandardCharsets.UTF_8));
        when(exportMapper.findById(9L, 42L)).thenReturn(task);
        when(exportStorage.exists("9/42.json")).thenReturn(true);
        when(exportStorage.size("9/42.json")).thenReturn(123L);
        when(exportStorage.resource("9/42.json")).thenReturn(resource);

        ExportFile file = exportService.download(42L);

        assertEquals(123L, file.size());
        assertEquals("offerdesk-export-42.json", file.fileName());
        assertEquals("application/json", file.contentType());
        assertEquals(resource, file.resource());
    }

    @Test
    void applicationScopeIncludesDataRightsEntitiesAndOmitsJobs() throws Exception {
        ExportTaskEntity task = runningTask();
        task.scope = "APPLICATIONS";
        when(exportMapper.findById(9L, 42L)).thenReturn(task);
        when(accountWriteGuard.exists(9L)).thenReturn(true);
        when(exportMapper.countExportRows(9L)).thenReturn(0L);
        when(exportMapper.findUser(9L)).thenReturn(java.util.Map.of("id", 9L));
        when(exportMapper.findProfile(9L)).thenReturn(java.util.Map.of(
                "user_id", 9L, "target_cities", "[\"广州\"]"));
        when(exportMapper.listApplications(9L)).thenReturn(List.of(java.util.Map.of("id", 1L)));
        when(exportMapper.listReviews(9L)).thenReturn(List.of(java.util.Map.of("id", 2L)));
        when(exportMapper.listTasks(9L)).thenReturn(List.of(java.util.Map.of("id", 3L)));
        when(exportMapper.listResumeImports(9L)).thenReturn(List.of(java.util.Map.of(
                "id", 4L, "parsed_snapshot", "[]")));
        when(exportMapper.listCareerEvents(9L)).thenReturn(List.of(java.util.Map.of("id", 5L)));

        java.util.concurrent.atomic.AtomicReference<String> uploaded =
                new java.util.concurrent.atomic.AtomicReference<>();
        doAnswer(invocation -> {
            java.io.InputStream input = invocation.getArgument(1);
            uploaded.set(new String(input.readAllBytes(), StandardCharsets.UTF_8));
            return "key";
        }).when(exportStorage).put(org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.any(java.io.InputStream.class),
                org.mockito.ArgumentMatchers.anyLong(), org.mockito.ArgumentMatchers.anyString());

        exportService.generate(9L, 42L, "APPLICATIONS", "JSON");

        com.fasterxml.jackson.databind.JsonNode entities = new ObjectMapper()
                .readTree(uploaded.get()).path("entities");
        assertTrue(entities.has("applications"));
        assertTrue(entities.has("reviews"));
        assertTrue(entities.has("tasks"));
        assertTrue(entities.has("resume_imports"));
        assertTrue(entities.has("career_events"));
        assertTrue(entities.has("user_profile"));
        assertFalse(entities.has("jobs"));
        assertFalse(entities.has("job_sources"));
        assertEquals("DONE", task.status);
    }

    private ExportTaskEntity runningTask() {
        ExportTaskEntity task = new ExportTaskEntity();
        task.id = 42L;
        task.userId = 9L;
        task.scope = "ALL";
        task.format = "JSON";
        task.status = "RUNNING";
        task.progress = 0;
        return task;
    }
}
