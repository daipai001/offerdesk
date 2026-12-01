package com.offerdesk.module.user.stats.service.impl;

import com.offerdesk.module.user.stats.service.StatsService;

import com.offerdesk.common.web.RequestContext;
import com.offerdesk.module.user.application.mapper.ApplicationMapper;
import com.offerdesk.module.user.job.mapper.JobMapper;
import com.offerdesk.module.user.task.mapper.TaskMapper;
import com.offerdesk.module.user.application.domain.vo.ApplicationStageVO;
import com.offerdesk.module.user.stats.domain.vo.ChannelCountVO;
import com.offerdesk.module.user.stats.domain.vo.StatsOverviewResponse;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

/**
 * 看板统计：岗位/投递/待办计数、投递漏斗与渠道分布。
 * 漏斗按每条投递到达过的最高阶段去重，避免同一投递重复计数。
 */
@Service
public class StatsServiceImpl implements StatsService {

    /** 渠道展示顺序，未知渠道会追加在末尾。 */
    private static final List<String> CHANNEL_ORDER =
            List.of("BOSS", "OFFICIAL", "REFERRAL", "GROUP", "OTHER");

    private final ApplicationMapper applicationMapper;
    private final JobMapper jobMapper;
    private final TaskMapper taskMapper;

    public StatsServiceImpl(ApplicationMapper applicationMapper, JobMapper jobMapper, TaskMapper taskMapper) {
        this.applicationMapper = applicationMapper;
        this.jobMapper = jobMapper;
        this.taskMapper = taskMapper;
    }

    /** 一次查询返回看板所需的全部统计。 */
    public StatsOverviewResponse overview() {
        long userId = RequestContext.requireUserId();
        long jobs = jobMapper.countAll(userId);
        long stashed = jobMapper.countByDecision(userId, "STASHED");
        long pendingTasks = taskMapper.countAllPending(userId);
        long active = applicationMapper.countActive(userId);

        Map<Long, Integer> bestRank = new HashMap<>();
        for (ApplicationStageVO row : applicationMapper.listStages(userId)) {
            if (row.applicationId == null) {
                continue;
            }
            bestRank.merge(row.applicationId, rankOf(row.status), Math::max);
        }
        long total = bestRank.size();

        List<StatsOverviewResponse.FunnelStage> funnel = List.of(
                new StatsOverviewResponse.FunnelStage("APPLIED", total),
                new StatsOverviewResponse.FunnelStage("VIEWED", countAtLeast(bestRank, 1)),
                new StatsOverviewResponse.FunnelStage("ASSESSMENT", countAtLeast(bestRank, 2)),
                new StatsOverviewResponse.FunnelStage("INTERVIEW", countAtLeast(bestRank, 3)),
                new StatsOverviewResponse.FunnelStage("OFFER", countAtLeast(bestRank, 4)));

        // 21 天成熟窗口：只统计已投递至少 21 天的样本，避免把刚投递的“在途”误读成失败。
        LocalDateTime cutoff = LocalDateTime.now(ZoneOffset.UTC).minusDays(21);
        Map<Long, Integer> maturedRank = new HashMap<>();
        for (ApplicationStageVO row : applicationMapper.listMaturedStages(userId, cutoff)) {
            if (row.applicationId != null) {
                maturedRank.merge(row.applicationId, rankOf(row.status), Math::max);
            }
        }
        long maturedTotal = maturedRank.size();
        List<StatsOverviewResponse.FunnelStage> maturedFunnel = List.of(
                new StatsOverviewResponse.FunnelStage("APPLIED", maturedTotal),
                new StatsOverviewResponse.FunnelStage("VIEWED", countAtLeast(maturedRank, 1)),
                new StatsOverviewResponse.FunnelStage("ASSESSMENT", countAtLeast(maturedRank, 2)),
                new StatsOverviewResponse.FunnelStage("INTERVIEW", countAtLeast(maturedRank, 3)),
                new StatsOverviewResponse.FunnelStage("OFFER", countAtLeast(maturedRank, 4)));
        long interviewCount = countAtLeast(maturedRank, 3);
        long offerCount = countAtLeast(maturedRank, 4);
        StatsOverviewResponse.Matured matured = new StatsOverviewResponse.Matured(
                maturedTotal, maturedFunnel, ratio(interviewCount, maturedTotal),
                ratio(offerCount, maturedTotal));

        return new StatsOverviewResponse(
                new StatsOverviewResponse.Counts(jobs, active, pendingTasks, stashed),
                total, funnel, channels(userId), matured);
    }

    /** 渠道计数补齐固定渠道，保证前端图表顺序稳定。 */
    private List<StatsOverviewResponse.ChannelStat> channels(long userId) {
        Map<String, Long> counts = new LinkedHashMap<>();
        CHANNEL_ORDER.forEach(channel -> counts.put(channel, 0L));
        for (ChannelCountVO row : applicationMapper.countByChannel(userId)) {
            String channel = row.channel == null || row.channel.isBlank() ? "OTHER" : row.channel;
            counts.merge(channel, row.total, Long::sum);
        }
        return counts.entrySet().stream()
                .map(entry -> new StatsOverviewResponse.ChannelStat(entry.getKey(), entry.getValue()))
                .toList();
    }

    /**
     * 阶段序号：APPLIED=0，VIEWED=1，ASSESSMENT=2，面试=3，Offer=4。
     * 终止状态本身不加分，靠时间线事件保留到达过的最高阶段。
     */
    private int rankOf(String status) {
        if (status == null) {
            return 0;
        }
        return switch (status) {
            case "VIEWED" -> 1;
            case "ASSESSMENT" -> 2;
            case "TECH1", "TECH2", "HR" -> 3;
            case "OFFER", "ACCEPTED" -> 4;
            default -> 0;
        };
    }

    private long countAtLeast(Map<Long, Integer> bestRank, int threshold) {
        return bestRank.values().stream().filter(rank -> rank >= threshold).count();
    }

    private BigDecimal ratio(long numerator, long denominator) {
        return denominator <= 0 ? BigDecimal.ZERO
                : BigDecimal.valueOf(numerator)
                        .divide(BigDecimal.valueOf(denominator), 4, RoundingMode.HALF_UP);
    }
}
