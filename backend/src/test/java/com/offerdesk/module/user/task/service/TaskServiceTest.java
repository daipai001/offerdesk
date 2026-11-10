package com.offerdesk.module.user.task.service;

import com.offerdesk.common.api.BizException;
import com.offerdesk.common.web.RequestContext;
import com.offerdesk.module.user.task.domain.dto.TaskUpdateRequest;
import com.offerdesk.module.user.task.domain.entity.TaskEntity;
import com.offerdesk.module.user.task.mapper.TaskMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.Test;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.Mock;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;
import com.offerdesk.module.user.task.service.impl.TaskServiceImpl;

@ExtendWith(MockitoExtension.class)
class TaskServiceTest {

    @Mock
    private TaskMapper taskMapper;

    private TaskServiceImpl taskService;

    @BeforeEach
    void setUp() {
        taskService = new TaskServiceImpl(taskMapper);
        RequestContext.setUserId(9L);
    }

    @AfterEach
    void tearDown() {
        RequestContext.clear();
    }

    @Test
    void deadlineTaskCannotBeCompletedWithoutApplying() {
        TaskEntity task = new TaskEntity();
        task.id = 1L;
        task.userId = 9L;
        task.jobId = 2L;
        task.taskType = "DEADLINE";
        task.status = "PENDING";
        when(taskMapper.findById(9L, 1L)).thenReturn(task);

        assertThrows(BizException.class,
                () -> taskService.update(1L, new TaskUpdateRequest("DONE", null, null, null)));
    }

    @Test
    void deadlineTaskCanBeSkipped() {
        TaskEntity task = new TaskEntity();
        task.id = 1L;
        task.userId = 9L;
        task.jobId = 2L;
        task.taskType = "DEADLINE";
        task.status = "PENDING";
        when(taskMapper.findById(9L, 1L)).thenReturn(task);
        when(taskMapper.completePending(9L, 1L, "SKIPPED", null, null, null, null)).thenReturn(1);

        taskService.update(1L, new TaskUpdateRequest("SKIP", null, null, null));
    }
}
