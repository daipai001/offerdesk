package com.offerdesk.module.user.stats.domain.vo;

import java.math.BigDecimal;
import java.util.List;

/**
 * 看板概览。漏斗按「投递曾到达过的阶段」去重统计，
 * 已结束的投递仍会保留在它到达过的最高阶段。
 */
public record StatsOverviewResponse(
        Counts counts,
        long total,
        List<FunnelStage> funnel,
        List<ChannelStat> channels,
        Matured matured) {

    /** 21 天成熟样本：只统计已投递至少 21 天的记录，避免把在途投递误读成失败。 */
    public record Matured(long total, List<FunnelStage> funnel,
            BigDecimal interviewRate, BigDecimal offerRate) {
    }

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
