package com.offerdesk.module.user.stats.domain.vo;

import java.util.List;

/**
 * 看板概览。漏斗按「投递曾到达过的阶段」去重统计，
 * 已结束的投递仍会保留在它到达过的最高阶段。
 */
public record StatsOverviewResponse(
        Counts counts,
        long total,
        List<FunnelStage> funnel,
        List<ChannelStat> channels) {

    /** 顶部三个数字与暂存岗位数。 */
    public record Counts(long jobs, long activeApplications, long pendingTasks, long stashedJobs) {
    }

    /** key 为阶段标识：APPLIED / VIEWED / ASSESSMENT / INTERVIEW / OFFER。 */
    public record FunnelStage(String key, long count) {
    }

    /** channel 为投递渠道原始值：BOSS / OFFICIAL / REFERRAL / GROUP / OTHER。 */
    public record ChannelStat(String channel, long count) {
    }
}
