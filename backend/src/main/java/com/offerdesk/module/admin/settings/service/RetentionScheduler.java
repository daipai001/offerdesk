package com.offerdesk.module.admin.settings.service;

import com.offerdesk.module.admin.audit.mapper.AdminAuditMapper;
import com.offerdesk.module.admin.auth.mapper.AdminSessionMapper;
import com.offerdesk.common.observability.mapper.AnalyzerLogMapper;
import com.offerdesk.module.user.career.service.CareerEventService;
import com.offerdesk.common.settings.service.SystemSettingsService;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.function.IntSupplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 保留策略清理：按管理端「保留策略」里的天数，物理删除过期的审计日志与解析日志。
 *
 * <p>四条约定：
 * <ol>
 *   <li>受「清理任务」开关控制：purgeJob=false 时整轮跳过，与注销清理共用同一个开关；</li>
 *   <li>分批删除（每批 1000 行、最多 50 批），单批独立提交，避免一次删除几百万行造成长事务与主从延迟；</li>
 *   <li>清理本身不写审计日志 —— 否则「清理审计」的记录会把审计表重新撑大；只打应用日志；</li>
 *   <li>时间用 UTC 计算，与数据库会话时区一致，避免阈值算错一天。</li>
 * </ol>
 */
@Component
public class RetentionScheduler {

    private static final Logger log = LoggerFactory.getLogger(RetentionScheduler.class);
    private static final int BATCH_SIZE = 1000;
    private static final int MAX_BATCHES = 50;
    /** 方向漏斗事件只用于近期转化分析，固定保留 180 天。 */
    private static final int CAREER_EVENT_RETENTION_DAYS = 180;

    private final AdminAuditMapper adminAuditMapper;
    private final AnalyzerLogMapper analyzerLogMapper;
    private final AdminSessionMapper adminSessionMapper;
    private final CareerEventService careerEventService;
    private final SystemSettingsService systemSettingsService;
    private final DatabaseBackupService databaseBackupService;

    public RetentionScheduler(AdminAuditMapper adminAuditMapper, AnalyzerLogMapper analyzerLogMapper,
            AdminSessionMapper adminSessionMapper, CareerEventService careerEventService,
            SystemSettingsService systemSettingsService, DatabaseBackupService databaseBackupService) {
        this.adminAuditMapper = adminAuditMapper;
        this.analyzerLogMapper = analyzerLogMapper;
        this.adminSessionMapper = adminSessionMapper;
        this.careerEventService = careerEventService;
        this.systemSettingsService = systemSettingsService;
        this.databaseBackupService = databaseBackupService;
    }

    /** 默认每天 03:40 执行，可用 offerdesk.retention.cron 覆盖。 */
    @Scheduled(cron = "${offerdesk.retention.cron:0 40 3 * * *}", zone = "Asia/Shanghai")
    public void purgeExpiredLogs() {
        if (!systemSettingsService.purgeJobEnabled()) {
            log.info("retention job paused by system settings, skip this round");
            return;
        }
        try {
            LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
            int audits = deleteInBatches(() -> adminAuditMapper.deleteOlderThan(
                    now.minusDays(systemSettingsService.auditRetentionDays()), BATCH_SIZE));
            int analyzers = deleteInBatches(() -> analyzerLogMapper.deleteOlderThan(
                    now.minusDays(systemSettingsService.analyzerRetentionDays()), BATCH_SIZE));
            int careerEvents = deleteInBatches(() -> careerEventService.purgeOlderThan(
                    now.minusDays(CAREER_EVENT_RETENTION_DAYS), BATCH_SIZE));
            // 会话行不参与「保留天数」配置：过期一天后直接清掉，避免表无限增长
            int sessions = adminSessionMapper.deleteExpired(now.minusDays(1));
            int backups = databaseBackupService.cleanupExpired();
            if (audits > 0 || analyzers > 0 || careerEvents > 0 || sessions > 0 || backups > 0) {
                log.info("retention purge done: audit_logs={}, analyzer_logs={}, career_events={}, admin_sessions={}",
                        audits, analyzers, careerEvents, sessions);
            }
        } catch (Exception ex) {
            log.error("retention purge failed", ex);
        }
    }

    private int deleteInBatches(IntSupplier batch) {
        int total = 0;
        for (int i = 0; i < MAX_BATCHES; i++) {
            int deleted = batch.getAsInt();
            total += deleted;
            if (deleted < BATCH_SIZE) {
                return total;
            }
        }
        // 达到批次上限说明积压较多，剩余部分留到下一轮，不在一轮里长时间占用数据库
        log.warn("retention purge hit batch cap: deleted={}, remaining expired rows stay for next round", total);
        return total;
    }
}
