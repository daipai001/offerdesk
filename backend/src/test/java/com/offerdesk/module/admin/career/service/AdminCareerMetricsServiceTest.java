package com.offerdesk.module.admin.career.service;

import com.offerdesk.module.admin.career.domain.entity.CareerEventCountRow;
import com.offerdesk.module.admin.career.domain.entity.CareerEventDailyRow;
import com.offerdesk.module.admin.career.domain.entity.CareerEventDirectionRow;
import com.offerdesk.module.admin.career.domain.entity.CareerFeedbackCountRow;
import com.offerdesk.module.admin.career.mapper.CareerMetricsMapper;
import com.offerdesk.module.admin.auth.security.AdminContext;
import com.offerdesk.module.admin.career.domain.vo.CareerMetricsVO;
import com.offerdesk.module.user.career.domain.entity.CareerDirectionRow;
import com.offerdesk.module.user.career.mapper.CareerMarketMapper;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.Test;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.Mock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.when;
import com.offerdesk.module.admin.career.service.impl.AdminCareerMetricsServiceImpl;

/** 漏斗聚合：事件计数、转化率和方向明细。 */
@ExtendWith(MockitoExtension.class)
class AdminCareerMetricsServiceTest {

    @Mock
    private CareerMetricsMapper metricsMapper;
    @Mock
    private CareerMarketMapper careerMarketMapper;

    private AdminCareerMetricsServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new AdminCareerMetricsServiceImpl(metricsMapper, careerMarketMapper);
        AdminContext.set(1L, 1L, "ops@test.local", List.of("OPS_ADMIN"), Set.of("career.read"));
    }

    @AfterEach
    void tearDown() {
        AdminContext.clear();
    }

    @Test
    void aggregatesFunnelAndDirectionRates() {
        when(metricsMapper.countEvents(org.mockito.ArgumentMatchers.any(LocalDateTime.class)))
                .thenReturn(List.of(
                        count("CAREER_PAGE_VIEW", 10, 5),
                        count("JOB_PICKER_VIEW", 4, 3),
                        count("REPORT_GENERATE", 2, 2),
                        count("OPTIMIZE_START", 1, 1),
                        count("APPLICATION_CREATE", 1, 1)));
        when(metricsMapper.countByDirection(org.mockito.ArgumentMatchers.any(LocalDateTime.class)))
                .thenReturn(List.of(
                        direction("FULLSTACK", "DIRECTION_CAPABILITY_VIEW", 6),
                        direction("FULLSTACK", "JOB_PICKER_DIRECTION_SELECT", 3),
                        direction("FULLSTACK", "REPORT_GENERATE", 2),
                        direction("FULLSTACK", "APPLICATION_CREATE", 1),
                        direction("BACKEND", "DIRECTION_CAPABILITY_VIEW", 4)));
        when(metricsMapper.countFeedback(org.mockito.ArgumentMatchers.any(LocalDateTime.class)))
                .thenReturn(List.of(feedback("FULLSTACK", 1)));
        CareerEventDailyRow daily = new CareerEventDailyRow();
        daily.dayKey = "2026-11-03";
        daily.eventType = "CAREER_PAGE_VIEW";
        daily.total = 10L;
        when(metricsMapper.daily(org.mockito.ArgumentMatchers.any(LocalDateTime.class)))
                .thenReturn(List.of(daily));
        when(careerMarketMapper.listDirections()).thenReturn(List.of(
                directionRow("FULLSTACK", "全栈开发"),
                directionRow("BACKEND", "后端开发")));

        CareerMetricsVO result = service.metrics(30);

        assertEquals(10, result.pageViews());
        assertEquals(5, result.pageUsers());
        assertEquals(4, result.pickerViews());
        assertEquals(2, result.reportGenerates());
        assertEquals(1, result.feedbacks());
        assertEquals("40.0", result.pickerRate().toPlainString());
        assertEquals("50.0", result.reportRate().toPlainString());
        assertEquals("50.0", result.applicationRate().toPlainString());
        assertEquals(2, result.directions().size());
        assertEquals("FULLSTACK", result.directions().get(0).directionCode());
        assertEquals(6, result.directions().get(0).capabilityViews());
        assertEquals(3, result.directions().get(0).directionSelects());
        assertEquals(1, result.directions().get(0).feedbacks());
        assertEquals(1, result.daily().size());
        assertEquals(180, service.metrics(365).days());
    }

    private static CareerEventCountRow count(String type, long total, long users) {
        CareerEventCountRow row = new CareerEventCountRow();
        row.eventType = type;
        row.total = total;
        row.users = users;
        return row;
    }

    private static CareerEventDirectionRow direction(String code, String type, long total) {
        CareerEventDirectionRow row = new CareerEventDirectionRow();
        row.directionCode = code;
        row.eventType = type;
        row.total = total;
        return row;
    }

    private static CareerFeedbackCountRow feedback(String code, long total) {
        CareerFeedbackCountRow row = new CareerFeedbackCountRow();
        row.directionCode = code;
        row.total = total;
        return row;
    }

    private static CareerDirectionRow directionRow(String code, String name) {
        CareerDirectionRow row = new CareerDirectionRow();
        row.code = code;
        row.name = name;
        return row;
    }
}
