package com.offerdesk.module.admin.overview.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.offerdesk.common.api.BizException;
import com.offerdesk.common.settings.service.SystemSettingsService;
import com.offerdesk.module.admin.overview.domain.vo.OverviewVO;
import com.offerdesk.module.admin.overview.mapper.AdminOverviewMapper;
import com.offerdesk.module.admin.overview.service.impl.AdminOverviewServiceImpl;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class AdminOverviewServiceTest {

    @Mock
    private AdminOverviewMapper mapper;
    @Mock
    private SystemSettingsService settings;

    private AdminOverviewServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new AdminOverviewServiceImpl(mapper, settings);
    }

    @Test
    void overviewBuildsKpisTrendAndHealthyAlert() {
        when(mapper.countActiveUsers(any(), any())).thenReturn(12L);
        when(mapper.countNewUsers(any(), any())).thenReturn(3L);
        when(mapper.countParses(any(), any())).thenReturn(100L);
        when(mapper.countParseSuccess(any(), any())).thenReturn(95L);
        when(mapper.findP95Latency(any(), any())).thenReturn(null);
        when(mapper.sumModelCost(any(), any())).thenReturn(null);
        when(mapper.countPendingRequests()).thenReturn(1L);
        when(mapper.countExports(any(), any())).thenReturn(10L);
        when(mapper.countExportFailures(any(), any())).thenReturn(0L);
        when(mapper.countDeletionDue(any())).thenReturn(0L);
        when(mapper.countAdminLoginFailures(any(), any())).thenReturn(0L);
        when(mapper.parseTrend(any(), any())).thenReturn(List.of(
                Map.of("day", "2026-12-01", "total", 10, "ok", 8)));
        when(mapper.errorDistribution(any(), any())).thenReturn(List.of(
                Map.of("label", "TIMEOUT", "total", 2)));
        when(settings.modelDailyBudgetCny()).thenReturn(new BigDecimal("100"));
        when(settings.purgeJobEnabled()).thenReturn(true);

        OverviewVO vo = service.overview("2026-12-01", "2026-12-03");

        assertEquals(12L, vo.kpis().activeUsers());
        assertEquals(3L, vo.kpis().newUsers());
        assertEquals(new BigDecimal("0.9500"), vo.kpis().parseSuccessRate());
        assertEquals(0, vo.kpis().p95LatencySeconds().compareTo(new BigDecimal("0.00")));
        assertEquals(new BigDecimal("0.00"), vo.kpis().modelCostCny());
        assertEquals(1L, vo.kpis().pendingRequests());
        assertEquals(1, vo.alerts().size());
        assertEquals("info", vo.alerts().get(0).level());
        assertNull(vo.alerts().get(0).target());
        assertEquals("2026-12-01", vo.parseTrend().get(0).date());
        assertEquals(10L, vo.parseTrend().get(0).count());
        assertEquals(new BigDecimal("0.8000"), vo.parseTrend().get(0).successRate());
        assertEquals("TIMEOUT", vo.errorDistribution().get(0).label());
        assertEquals(2L, vo.errorDistribution().get(0).count());
        assertTrue(vo.generatedAt() != null);
    }

    @Test
    void overviewRaisesAllThresholdAlerts() {
        when(mapper.countActiveUsers(any(), any())).thenReturn(12L);
        when(mapper.countNewUsers(any(), any())).thenReturn(3L);
        when(mapper.countParses(any(), any())).thenReturn(10L);
        when(mapper.countParseSuccess(any(), any())).thenReturn(5L);
        when(mapper.findP95Latency(any(), any())).thenReturn(13000);
        when(mapper.sumModelCost(any(), any())).thenReturn(new BigDecimal("60"));
        when(mapper.countPendingRequests()).thenReturn(5L);
        when(mapper.countExports(any(), any())).thenReturn(10L);
        when(mapper.countExportFailures(any(), any())).thenReturn(2L);
        when(mapper.countDeletionDue(any())).thenReturn(2L);
        when(mapper.countAdminLoginFailures(any(), any())).thenReturn(5L);
        when(mapper.parseTrend(any(), any())).thenReturn(List.of());
        when(mapper.errorDistribution(any(), any())).thenReturn(List.of());
        when(settings.modelDailyBudgetCny()).thenReturn(new BigDecimal("10"));
        when(settings.purgeJobEnabled()).thenReturn(false);

        OverviewVO vo = service.overview("2026-12-01", "2026-12-03");

        assertEquals(new BigDecimal("0.5000"), vo.kpis().parseSuccessRate());
        assertEquals(new BigDecimal("13.00"), vo.kpis().p95LatencySeconds());
        assertEquals(new BigDecimal("60.00"), vo.kpis().modelCostCny());
        assertEquals(8, vo.alerts().size());
        assertEquals(2, vo.alerts().stream().filter(a -> "bad".equals(a.level())).count());
        assertEquals(6, vo.alerts().stream().filter(a -> "warn".equals(a.level())).count());
        assertTrue(vo.alerts().stream().anyMatch(a -> "/parses".equals(a.target())));
        assertTrue(vo.alerts().stream().anyMatch(a -> "/requests".equals(a.target())));
        assertTrue(vo.alerts().stream().anyMatch(a -> "/settings".equals(a.target())));
        assertTrue(vo.alerts().stream().anyMatch(a -> "/audit".equals(a.target())));
    }

    @Test
    void overviewRejectsInvalidDateRanges() {
        assertThrows(BizException.class, () -> service.overview("bad-date", null));
        assertThrows(BizException.class, () -> service.overview("2026-12-05", "2026-12-01"));
        assertThrows(BizException.class, () -> service.overview("2026-01-01", "2026-12-31"));
    }

    @Test
    void overviewDefaultsToLastSevenDaysWhenDatesBlank() {
        when(mapper.countActiveUsers(any(), any())).thenReturn(0L);
        when(mapper.countNewUsers(any(), any())).thenReturn(0L);
        when(mapper.countParses(any(), any())).thenReturn(0L);
        when(mapper.countParseSuccess(any(), any())).thenReturn(0L);
        when(mapper.findP95Latency(any(), any())).thenReturn(null);
        when(mapper.sumModelCost(any(), any())).thenReturn(BigDecimal.ZERO);
        when(mapper.countPendingRequests()).thenReturn(0L);
        when(mapper.countExports(any(), any())).thenReturn(0L);
        when(mapper.countExportFailures(any(), any())).thenReturn(0L);
        when(mapper.countDeletionDue(any())).thenReturn(0L);
        when(mapper.countAdminLoginFailures(any(), any())).thenReturn(0L);
        when(mapper.parseTrend(any(), any())).thenReturn(List.of());
        when(mapper.errorDistribution(any(), any())).thenReturn(List.of());
        when(settings.modelDailyBudgetCny()).thenReturn(BigDecimal.ZERO);
        when(settings.purgeJobEnabled()).thenReturn(true);

        OverviewVO vo = service.overview(null, null);

        assertEquals(1, vo.alerts().size());
        assertEquals("info", vo.alerts().get(0).level());
    }
}
