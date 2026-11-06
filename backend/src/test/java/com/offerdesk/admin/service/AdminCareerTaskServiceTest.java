package com.offerdesk.admin.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.offerdesk.admin.mapper.AdminCareerMapper;
import com.offerdesk.admin.security.AdminContext;
import com.offerdesk.admin.vo.CareerTaskVO;
import com.offerdesk.user.entity.JobEntity;
import com.offerdesk.user.service.CareerMarketService;
import java.util.List;
import java.util.Set;
import java.util.function.IntConsumer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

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
    private AdminAuditService adminAuditService;

    private AdminCareerTaskService service;

    @BeforeEach
    void setUp() {
        setAdminContext();
        service = new AdminCareerTaskService(taskExecutor, careerMarketService,
                adminCareerService, adminCareerMapper, adminAuditService);
        when(adminCareerMapper.listParsedJobOwners()).thenReturn(List.of(new JobEntity(), new JobEntity()));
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
            return new com.offerdesk.admin.vo.CareerExtractionRebuildVO(1, 1, 0);
        });

        CareerTaskVO started = service.startExtractionRebuild("127.0.0.1");
        setAdminContext();
        CareerTaskVO status = service.status(started.id());

        assertEquals("SUCCESS", status.status());
        assertEquals(1, status.total());
        assertEquals(1, status.succeeded());
    }
}
