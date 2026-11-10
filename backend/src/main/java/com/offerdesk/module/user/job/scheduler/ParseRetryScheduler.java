package com.offerdesk.module.user.job.scheduler;

import com.offerdesk.module.user.job.domain.entity.JobEntity;
import com.offerdesk.module.user.job.mapper.JobMapper;
import com.offerdesk.module.user.job.service.JobService;
import com.offerdesk.common.settings.service.SystemSettingsService;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 解析失败自动重试调度：默认每 10 分钟扫一批失败岗位，每个岗位最多自动重试 3 次。
 *
 * <p>三条约束：
 * <ol>
 *   <li>管理端「自动重试」开关关闭时整轮跳过，只保留管理端手动重试；</li>
 *   <li>尝试次数以 analyzer_logs 行数为准（每次尝试都写日志），到达上限后不再自动重试，
 *       把问题留给管理端人工处理，避免无限重试持续消耗模型成本；</li>
 *   <li>每轮只取少量候选（默认 5 个），解析是同步调用，避免一个调度周期跑太久。</li>
 * </ol>
 */
@Component
public class ParseRetryScheduler {

    private static final Logger log = LoggerFactory.getLogger(ParseRetryScheduler.class);
    private static final int BATCH_SIZE = 5;
    private static final int MAX_ATTEMPTS = 3;
    /** 刚失败的岗位先不做自动重试，留给用户自己重试，避免瞬间打模型。 */
    private static final Duration MIN_AGE = Duration.ofMinutes(10);

    private final JobMapper jobMapper;
    private final JobService jobService;
    private final SystemSettingsService systemSettingsService;

    public ParseRetryScheduler(JobMapper jobMapper, JobService jobService,
            SystemSettingsService systemSettingsService) {
        this.jobMapper = jobMapper;
        this.jobService = jobService;
        this.systemSettingsService = systemSettingsService;
    }

    @Scheduled(fixedDelayString = "${offerdesk.parse.retry-delay-ms:600000}",
            initialDelayString = "${offerdesk.parse.retry-initial-delay-ms:120000}")
    public void retryFailedParses() {
        if (!systemSettingsService.autoRetryEnabled()) {
            return;
        }
        try {
            LocalDateTime before = LocalDateTime.now(ZoneOffset.UTC).minus(MIN_AGE);
            List<JobEntity> candidates = jobMapper.listParseRetryCandidates(before, MAX_ATTEMPTS, BATCH_SIZE);
            for (JobEntity job : candidates) {
                // AUTO：AI 可用且已授权时走模型，否则自动退回规则引擎
                String outcome = jobService.reparseForAdmin(job.userId, job.id, "AUTO");
                log.info("auto retry parse job={} user={} outcome={}", job.id, job.userId, outcome);
            }
        } catch (Exception ex) {
            log.error("parse retry scheduler failed", ex);
        }
    }
}
