package com.offerdesk.module.admin.career.service.impl;

import com.offerdesk.module.admin.career.service.AdminCareerMetricsService;

import com.offerdesk.module.admin.career.domain.entity.CareerEventCountRow;
import com.offerdesk.module.admin.career.domain.entity.CareerEventDailyRow;
import com.offerdesk.module.admin.career.domain.entity.CareerEventDirectionRow;
import com.offerdesk.module.admin.career.domain.entity.CareerFeedbackCountRow;
import com.offerdesk.module.admin.career.mapper.CareerMetricsMapper;
import com.offerdesk.module.admin.auth.security.AdminContext;
import com.offerdesk.module.admin.career.domain.vo.CareerMetricDailyVO;
import com.offerdesk.module.admin.career.domain.vo.CareerMetricDirectionVO;
import com.offerdesk.module.admin.career.domain.vo.CareerMetricsVO;
import com.offerdesk.module.user.career.domain.entity.CareerDirectionRow;
import com.offerdesk.module.user.career.mapper.CareerMarketMapper;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

import com.offerdesk.module.admin.auth.security.AdminPermissions;
/** 管理端职业方向漏斗统计。 */
@Service
public class AdminCareerMetricsServiceImpl implements AdminCareerMetricsService {

    private final CareerMetricsMapper metricsMapper;
    private final CareerMarketMapper careerMarketMapper;

    public AdminCareerMetricsServiceImpl(CareerMetricsMapper metricsMapper,
            CareerMarketMapper careerMarketMapper) {
        this.metricsMapper = metricsMapper;
        this.careerMarketMapper = careerMarketMapper;
    }

    public CareerMetricsVO metrics(Integer days) {
        AdminContext.requirePermission(AdminPermissions.CAREER_READ);
        int window = days == null ? 30 : Math.max(1, Math.min(180, days));
        LocalDateTime since = LocalDateTime.now(ZoneOffset.UTC).minusDays(window);

        Map<String, CareerEventCountRow> totals = new HashMap<>();
        for (CareerEventCountRow row : metricsMapper.countEvents(since)) {
            totals.put(row.eventType, row);
        }
        Map<String, Map<String, Long>> byDirection = new LinkedHashMap<>();
        for (CareerEventDirectionRow row : metricsMapper.countByDirection(since)) {
            byDirection.computeIfAbsent(row.directionCode, key -> new HashMap<>())
                    .merge(row.eventType, row.total == null ? 0 : row.total, Long::sum);
        }
        Map<String, Long> feedbackByDirection = new HashMap<>();
        long feedbackTotal = 0;
        for (CareerFeedbackCountRow row : metricsMapper.countFeedback(since)) {
            long value = row.total == null ? 0 : row.total;
            feedbackByDirection.put(row.directionCode, value);
            feedbackTotal += value;
        }
        Map<String, String> directionNames = new HashMap<>();
        for (CareerDirectionRow row : careerMarketMapper.listDirections()) {
            directionNames.put(row.code, row.name);
        }

        long pageViews = count(totals, "CAREER_PAGE_VIEW");
        long pageUsers = users(totals, "CAREER_PAGE_VIEW");
        long pickerViews = count(totals, "JOB_PICKER_VIEW");
        long reportGenerates = count(totals, "REPORT_GENERATE");
        long optimizeStarts = count(totals, "OPTIMIZE_START");
        long applications = count(totals, "APPLICATION_CREATE");

        List<CareerMetricDirectionVO> directions = new ArrayList<>();
        for (Map.Entry<String, Map<String, Long>> entry : byDirection.entrySet()) {
            Map<String, Long> values = entry.getValue();
            directions.add(new CareerMetricDirectionVO(
                    entry.getKey(),
                    directionNames.getOrDefault(entry.getKey(), entry.getKey()),
                    values.getOrDefault("DIRECTION_CAPABILITY_VIEW", 0L),
                    values.getOrDefault("JOB_PICKER_DIRECTION_SELECT", 0L),
                    values.getOrDefault("REPORT_GENERATE", 0L),
                    values.getOrDefault("APPLICATION_CREATE", 0L),
                    feedbackByDirection.getOrDefault(entry.getKey(), 0L)));
        }
        directions.sort(Comparator.comparingLong(CareerMetricDirectionVO::reports).reversed()
                .thenComparing(CareerMetricDirectionVO::capabilityViews, Comparator.reverseOrder())
                .thenComparing(CareerMetricDirectionVO::directionName));

        Map<String, long[]> dailyMap = new LinkedHashMap<>();
        for (CareerEventDailyRow row : metricsMapper.daily(since)) {
            long[] values = dailyMap.computeIfAbsent(row.dayKey, key -> new long[3]);
            switch (row.eventType) {
                case "CAREER_PAGE_VIEW" -> values[0] += row.total == null ? 0 : row.total;
                case "REPORT_GENERATE" -> values[1] += row.total == null ? 0 : row.total;
                case "APPLICATION_CREATE" -> values[2] += row.total == null ? 0 : row.total;
                default -> {
                }
            }
        }
        List<CareerMetricDailyVO> daily = dailyMap.entrySet().stream()
                .map(entry -> new CareerMetricDailyVO(entry.getKey(), entry.getValue()[0],
                        entry.getValue()[1], entry.getValue()[2]))
                .toList();

        return new CareerMetricsVO(window, pageViews, pageUsers, pickerViews, reportGenerates,
                optimizeStarts, applications, feedbackTotal,
                percent(pickerViews, pageViews), percent(reportGenerates, pickerViews),
                percent(optimizeStarts, reportGenerates), percent(applications, reportGenerates),
                List.copyOf(directions), daily);
    }

    private static long count(Map<String, CareerEventCountRow> totals, String type) {
        CareerEventCountRow row = totals.get(type);
        return row == null || row.total == null ? 0 : row.total;
    }

    private static long users(Map<String, CareerEventCountRow> totals, String type) {
        CareerEventCountRow row = totals.get(type);
        return row == null || row.users == null ? 0 : row.users;
    }

    private static BigDecimal percent(long numerator, long denominator) {
        if (denominator <= 0) {
            return BigDecimal.ZERO;
        }
        return BigDecimal.valueOf(numerator * 100.0 / denominator)
                .setScale(1, RoundingMode.HALF_UP);
    }
}
