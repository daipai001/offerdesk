package com.offerdesk.user.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.offerdesk.common.api.BizException;
import com.offerdesk.common.ratelimit.RateLimitService;
import com.offerdesk.common.web.RequestContext;
import com.offerdesk.user.dto.ExportRequest;
import com.offerdesk.user.entity.ExportTaskEntity;
import com.offerdesk.user.mapper.ExportMapper;
import com.offerdesk.user.vo.ExportTaskVO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.core.task.TaskRejectedException;

@ExtendWith(MockitoExtension.class)
class ExportServiceTest {

    @Mock
    private ExportMapper exportMapper;
    @Mock
    private RateLimitService rateLimitService;
    @Mock
    private ApplicationEventPublisher eventPublisher;

    private ExportService exportService;

    @BeforeEach
    void setUp() {
        exportService = new ExportService(exportMapper, new ObjectMapper(), rateLimitService,
                eventPublisher, "./target/test-exports");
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
