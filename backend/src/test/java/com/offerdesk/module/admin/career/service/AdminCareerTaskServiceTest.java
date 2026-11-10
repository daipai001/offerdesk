package com.offerdesk.module.admin.career.service;

import com.offerdesk.module.admin.career.domain.entity.AdminCareerTaskEntity;
import com.offerdesk.module.admin.career.mapper.AdminCareerMapper;
import com.offerdesk.module.admin.career.mapper.AdminCareerTaskMapper;
import com.offerdesk.module.admin.auth.security.AdminContext;
import com.offerdesk.module.admin.career.domain.vo.CareerTaskVO;
import com.offerdesk.module.user.job.domain.entity.JobEntity;
import com.offerdesk.module.user.career.service.CareerMarketService;
import java.time.LocalDateTime;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.IntConsumer;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.Test;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.Mock;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import com.offerdesk.module.admin.audit.service.AdminAuditService;
import com.offerdesk.module.admin.career.service.impl.AdminCareerTaskServiceImpl;

@ExtendWith(MockitoExtension.class)
class AdminCareerTaskServiceTest {

    @Mock
    private ThreadPoolTaskExecutor taskExecutor;
    @Mock
    private CareerMarketService careerMarketService;
    @Mock
    private AdminCareerService adminCareerService;
    @Mock
    private AdminCareerMapper adminCareerMapper;
    @Mock
    private AdminCareerTaskMapper taskMapper;
    @Mock
    private AdminAuditService adminAuditService;

    private final Map<String, AdminCareerTaskEntity> stored = new ConcurrentHashMap<>();
    private AdminCareerTaskServiceImpl service;

    @BeforeEach
    void setUp() {
        setAdminContext();
        service = new AdminCareerTaskServiceImpl(taskExecutor, careerMarketService,
                adminCareerService, adminCareerMapper, taskMapper, adminAuditService);
        when(adminCareerMapper.listParsedJobOwners())
                .thenReturn(List.of(new JobEntity(), new JobEntity()));
        when(taskMapper.findRunning(anyString())).thenReturn(null);
        when(taskMapper.findById(anyString())).thenAnswer(invocation ->
                stored.get(invocation.getArgument(0)));
        doAnswer(invocation -> {
            AdminCareerTaskEntity task = invocation.getArgument(0);
            stored.put(task.id, task);
            return 1;
        }).when(taskMapper).insert(any());
        when(taskMapper.updateProgress(anyString(), anyInt())).thenAnswer(invocation -> {
            AdminCareerTaskEntity task = stored.get(invocation.getArgument(0));
            if (task != null) task.processed = invocation.getArgument(1);
            return 1;
        });
        doAnswer(invocation -> {
            AdminCareerTaskEntity task = stored.get(invocation.getArgument(0));
            if (task != null) {
                task.status = invocation.getArgument(1);
                task.total = invocation.getArgument(2);
                task.processed = invocation.getArgument(3);
                task.succeeded = invocation.getArgument(4);
                task.failed = invocation.getArgument(5);
                task.message = invocation.getArgument(6);
                task.finishedAt = invocation.getArgument(7);
            }
            return 1;
        }).when(taskMapper).finish(anyString(), anyString(), anyInt(), anyInt(), anyInt(),
                anyInt(), anyString(), any(LocalDateTime.class));
        doAnswer(invocation -> {
            invocation.<Runnable>getArgument(0).run();
            return null;
        }).when(taskExecutor).execute(any());
    }

    private static void setAdminContext() {
        AdminContext.set(7L, 1L, "ops@example.com", List.of("OPS_ADMIN"),
                Set.of("career.manage"));
    }

    @AfterEach
    void tearDown() {
        AdminContext.clear();
    }

    @Test
    void marketRebuildReturnsCompletedTaskAndAudits() {
        when(careerMarketService.rebuildAll(any(IntConsumer.class))).thenAnswer(invocation -> {
            IntConsumer progress = invocation.getArgument(0);
            progress.accept(1);
            progress.accept(2);
            return new CareerMarketService.RebuildResult(2, 2, 0, 0, 3, 8);
        });

        CareerTaskVO started = service.startMarketRebuild("127.0.0.1");
        setAdminContext();
        CareerTaskVO status = service.status(started.id());

        assertEquals("SUCCESS", status.status());
        assertEquals(2, status.total());
        assertEquals(2, status.processed());
        assertEquals(2, status.succeeded());
        assertEquals(0, status.failed());
        verify(adminAuditService).log(eq(null), eq("CAREER_REBUILD"), eq("JOB_CLUSTER"),
                eq(null), eq("SUCCESS"), any(), eq("127.0.0.1"));
    }

    @Test
    void extractionRebuildReturnsCompletedTask() {
        when(adminCareerService.runExtractionRebuild(any(IntConsumer.class))).thenAnswer(invocation -> {
            IntConsumer progress = invocation.getArgument(0);
            progress.accept(1);
            progress.accept(2);
            return new com.offerdesk.module.admin.career.domain.vo.CareerExtractionRebuildVO(2, 2, 0);
        });

        CareerTaskVO started = service.startExtractionRebuild("127.0.0.1");
        setAdminContext();
        CareerTaskVO status = service.status(started.id());

        assertEquals("SUCCESS", status.status());
        assertEquals(2, status.total());
        assertEquals(2, status.succeeded());
    }
}
