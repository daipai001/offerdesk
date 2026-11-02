package com.offerdesk.user.service;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

import com.offerdesk.common.api.BizException;
import com.offerdesk.common.web.RequestContext;
import com.offerdesk.user.dto.TaskUpdateRequest;
import com.offerdesk.user.entity.TaskEntity;
import com.offerdesk.user.mapper.TaskMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class TaskServiceTest {

    @Mock
    private TaskMapper taskMapper;

    private TaskService taskService;

    @BeforeEach
    void setUp() {
        taskService = new TaskService(taskMapper);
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

