package com.offerdesk.admin.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.offerdesk.admin.mapper.AdminOverviewMapper;
import com.offerdesk.admin.vo.OverviewVO;
import com.offerdesk.common.api.BizException;
import com.offerdesk.common.api.ErrorCode;
import com.offerdesk.user.mapper.SystemSettingsMapper;
import com.offerdesk.user.service.SystemSettingsService;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

/**
 * 运营总览：跨表聚合 KPI、告警、解析趋势与错误分布。
 *
 * <p>口径说明：
 * <ul>
 *   <li>活跃用户用 users.updated_at 近似（库里没有专门的活跃时间列）；</li>
 *   <li>解析指标全部来自 analyzer_logs；P95 取降序第 floor(5%) 个样本；</li>
 *   <li>告警是基于当前数据算出来的运营提示，不落库（实时计算，避免告警状态过期）；</li>
 *   <li>区间最长 90 天，避免一次扫太多数据。</li>
 * </ul>
 */
@Service
public class AdminOverviewService {

    private static final int DEFAULT_RANGE_DAYS = 7;
    private static final int MAX_RANGE_DAYS = 90;
    private static final BigDecimal SUCCESS_RATE_THRESHOLD = new BigDecimal("0.9");
    private static final long PENDING_REQUESTS_THRESHOLD = 5;
    private static final String MODEL_CONFIG_KEY = "model.config";
    private static final BigDecimal DEFAULT_DAILY_BUDGET = new BigDecimal("200");

    private final AdminOverviewMapper adminOverviewMapper;
    private final SystemSettingsMapper systemSettingsMapper;
    private final SystemSettingsService systemSettingsService;
    private final ObjectMapper objectMapper;

    public AdminOverviewService(AdminOverviewMapper adminOverviewMapper,
            SystemSettingsMapper systemSettingsMapper, SystemSettingsService systemSettingsService,
            ObjectMapper objectMapper) {
        this.adminOverviewMapper = adminOverviewMapper;
        this.systemSettingsMapper = systemSettingsMapper;
        this.systemSettingsService = systemSettingsService;
        this.objectMapper = objectMapper;
    }

    public OverviewVO overview(String from, String to) {
        LocalDate toDate = parseDate(to, "to", LocalDate.now(ZoneOffset.UTC));
        LocalDate fromDate = parseDate(from, "from", toDate.minusDays(DEFAULT_RANGE_DAYS - 1L));
        if (fromDate.isAfter(toDate)) {
            throw new BizException(ErrorCode.INVALID_PARAM, "from 不能晚于 to");
        }
        long days = ChronoUnit.DAYS.between(fromDate, toDate) + 1;
        if (days > MAX_RANGE_DAYS) {
            throw new BizException(ErrorCode.INVALID_PARAM, "时间范围最长 " + MAX_RANGE_DAYS + " 天");
        }
        LocalDateTime fromTime = fromDate.atStartOfDay();
        LocalDateTime toTime = toDate.plusDays(1).atStartOfDay();

        long activeUsers = adminOverviewMapper.countActiveUsers(fromTime, toTime);
        long newUsers = adminOverviewMapper.countNewUsers(fromTime, toTime);
        long parses = adminOverviewMapper.countParses(fromTime, toTime);
        long parseOk = adminOverviewMapper.countParseSuccess(fromTime, toTime);
        BigDecimal successRate = ratio(parseOk, parses);
        BigDecimal p95Seconds = p95Seconds(fromTime, toTime, parses);
        BigDecimal cost = adminOverviewMapper.sumModelCost(fromTime, toTime);
        if (cost == null) {
            cost = BigDecimal.ZERO;
        }
        cost = cost.setScale(2, RoundingMode.HALF_UP);
        long pending = adminOverviewMapper.countPendingRequests();

        List<OverviewVO.TrendPoint> trend = adminOverviewMapper.parseTrend(fromTime, toTime).stream()
                .map(this::toTrendPoint)
                .toList();
        List<OverviewVO.ErrorBucket> errors = adminOverviewMapper.errorDistribution(fromTime, toTime).stream()
                .map(this::toErrorBucket)
                .toList();
        List<OverviewVO.Alert> alerts = buildAlerts(parses, parseOk, successRate, pending, cost, days);

        OverviewVO.Kpis kpis = new OverviewVO.Kpis(activeUsers, newUsers, successRate, p95Seconds, cost, pending);
        return new OverviewVO(kpis, alerts, trend, errors, OffsetDateTime.now(ZoneOffset.UTC));
    }

    // ------------------------------------------------------------------

    private List<OverviewVO.Alert> buildAlerts(long parses, long parseOk, BigDecimal successRate,
            long pending, BigDecimal cost, long days) {
        List<OverviewVO.Alert> alerts = new ArrayList<>();
        if (parses > 0 && successRate.compareTo(SUCCESS_RATE_THRESHOLD) < 0) {
            BigDecimal percent = successRate.multiply(BigDecimal.valueOf(100)).setScale(1, RoundingMode.HALF_UP);
            alerts.add(new OverviewVO.Alert("warn", "解析成功率偏低",
                    "成功率 " + percent + "%，失败 " + (parses - parseOk) + " 次", "/parses"));
        }
        if (pending >= PENDING_REQUESTS_THRESHOLD) {
            alerts.add(new OverviewVO.Alert("warn", "待处理工单积压",
                    "当前 " + pending + " 件待处理（导出/删除）", "/requests"));
        }
        BigDecimal budget = dailyBudget();
        BigDecimal avgDailyCost = cost.divide(BigDecimal.valueOf(days), 2, RoundingMode.HALF_UP);
        if (budget.signum() > 0 && avgDailyCost.compareTo(budget) > 0) {
            alerts.add(new OverviewVO.Alert("bad", "模型成本超出预算",
                    "日均 ¥" + avgDailyCost + "，每日预算 ¥" + budget, "/settings"));
        }
        if (!systemSettingsService.purgeJobEnabled()) {
            alerts.add(new OverviewVO.Alert("warn", "注销清理任务已暂停",
                    "请在系统设置中恢复清理任务", "/settings"));
        }
        if (alerts.isEmpty()) {
            alerts.add(new OverviewVO.Alert("info", "运行正常", "所选区间内没有异常指标", null));
        }
        return alerts;
    }

    /** P95：样本降序后取第 floor(5%) 个；无样本返回 0。 */
    private BigDecimal p95Seconds(LocalDateTime fromTime, LocalDateTime toTime, long parses) {
        if (parses == 0) {
            return BigDecimal.ZERO;
        }
        Integer latencyMs = adminOverviewMapper.findLatencyAtDescOffset(fromTime, toTime,
                (int) Math.floor(parses * 0.05));
        if (latencyMs == null) {
            return BigDecimal.ZERO;
        }
        return BigDecimal.valueOf(latencyMs).divide(BigDecimal.valueOf(1000), 2, RoundingMode.HALF_UP);
    }

    private OverviewVO.TrendPoint toTrendPoint(Map<String, Object> row) {
        long total = toLong(row.get("total"));
        long ok = toLong(row.get("ok"));
        return new OverviewVO.TrendPoint(String.valueOf(row.get("day")), total, ratio(ok, total));
    }

    private OverviewVO.ErrorBucket toErrorBucket(Map<String, Object> row) {
        return new OverviewVO.ErrorBucket(String.valueOf(row.get("label")), toLong(row.get("total")));
    }

    private static BigDecimal ratio(long ok, long total) {
        if (total <= 0) {
            return BigDecimal.ZERO;
        }
        return BigDecimal.valueOf(ok).divide(BigDecimal.valueOf(total), 4, RoundingMode.HALF_UP);
    }

    private static long toLong(Object value) {
        return value instanceof Number number ? number.longValue() : 0L;
    }

    private BigDecimal dailyBudget() {
        String json = systemSettingsMapper.findValue(MODEL_CONFIG_KEY);
        if (json == null || json.isBlank()) {
            return DEFAULT_DAILY_BUDGET;
        }
        try {
            Map<String, Object> config = objectMapper.readValue(json, new TypeReference<Map<String, Object>>() {
            });
            Object value = config.get("dailyBudgetCny");
            return value instanceof Number number ? BigDecimal.valueOf(number.doubleValue()) : DEFAULT_DAILY_BUDGET;
        } catch (JsonProcessingException ex) {
            return DEFAULT_DAILY_BUDGET;
        }
    }

    private LocalDate parseDate(String value, String field, LocalDate defaultValue) {
        if (value == null || value.isBlank()) {
            return defaultValue;
        }
        try {
            return LocalDate.parse(value.trim());
        } catch (DateTimeParseException ex) {
            throw new BizException(ErrorCode.INVALID_PARAM, field + " 日期格式应为 yyyy-MM-dd");
        }
    }
}