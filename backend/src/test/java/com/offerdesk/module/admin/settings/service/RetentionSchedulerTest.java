package com.offerdesk.module.admin.settings.service;

import com.offerdesk.module.admin.audit.mapper.AdminAuditMapper;
import com.offerdesk.module.admin.auth.mapper.AdminSessionMapper;
import com.offerdesk.common.observability.mapper.AnalyzerLogMapper;
import com.offerdesk.module.user.career.service.CareerEventService;
import com.offerdesk.common.settings.service.SystemSettingsService;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.Mock;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 保留策略清理：开关关闭整轮不跑；开启时按配置天数计算阈值并分批删除。
 */
@ExtendWith(MockitoExtension.class)
class RetentionSchedulerTest {

    private static final int BATCH_SIZE = 1000;

    @Mock
    private AdminAuditMapper adminAuditMapper;
    @Mock
    private AnalyzerLogMapper analyzerLogMapper;
    @Mock
    private AdminSessionMapper adminSessionMapper;
    @Mock
    private CareerEventService careerEventService;
    @Mock
    private SystemSettingsService systemSettingsService;
    @Mock
    private DatabaseBackupService databaseBackupService;

    private RetentionScheduler scheduler;

    @BeforeEach
    void setUp() {
        scheduler = new RetentionScheduler(adminAuditMapper, analyzerLogMapper, adminSessionMapper,
                careerEventService, systemSettingsService, databaseBackupService);
    }

    @Test
    void switchOffSkipsWholeRound() {
        when(systemSettingsService.purgeJobEnabled()).thenReturn(false);
        scheduler.purgeExpiredLogs();
        verifyNoInteractions(adminAuditMapper, analyzerLogMapper, adminSessionMapper, careerEventService);
    }

    @Test
    void thresholdsFollowConfiguredRetentionDays() {
        when(systemSettingsService.purgeJobEnabled()).thenReturn(true);
        when(systemSettingsService.auditRetentionDays()).thenReturn(90);
        when(systemSettingsService.analyzerRetentionDays()).thenReturn(7);
        when(adminAuditMapper.deleteOlderThan(any(LocalDateTime.class), eq(BATCH_SIZE))).thenReturn(0);
        when(analyzerLogMapper.deleteOlderThan(any(LocalDateTime.class), eq(BATCH_SIZE))).thenReturn(0);
        when(adminSessionMapper.deleteExpired(any(LocalDateTime.class))).thenReturn(0);
        when(careerEventService.purgeOlderThan(any(LocalDateTime.class), eq(BATCH_SIZE))).thenReturn(0);

        scheduler.purgeExpiredLogs();

        ArgumentCaptor<LocalDateTime> auditBefore = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(adminAuditMapper).deleteOlderThan(auditBefore.capture(), eq(BATCH_SIZE));
        ArgumentCaptor<LocalDateTime> analyzerBefore = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(analyzerLogMapper).deleteOlderThan(analyzerBefore.capture(), eq(BATCH_SIZE));
        ArgumentCaptor<LocalDateTime> careerBefore = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(careerEventService).purgeOlderThan(careerBefore.capture(), eq(BATCH_SIZE));

        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        assertTrue(Math.abs(java.time.Duration.between(auditBefore.getValue(), now.minusDays(90)).getSeconds()) < 60);
        assertTrue(Math.abs(java.time.Duration.between(analyzerBefore.getValue(), now.minusDays(7)).getSeconds()) < 60);
        assertTrue(Math.abs(java.time.Duration.between(careerBefore.getValue(), now.minusDays(180)).getSeconds()) < 60);
    }

    @Test
    void fullBatchTriggersAnotherRoundUntilShortBatch() {
        when(systemSettingsService.purgeJobEnabled()).thenReturn(true);
        when(systemSettingsService.auditRetentionDays()).thenReturn(730);
        when(systemSettingsService.analyzerRetentionDays()).thenReturn(30);
        when(adminAuditMapper.deleteOlderThan(any(LocalDateTime.class), eq(BATCH_SIZE)))
                .thenReturn(BATCH_SIZE, BATCH_SIZE, 12);
        when(analyzerLogMapper.deleteOlderThan(any(LocalDateTime.class), eq(BATCH_SIZE))).thenReturn(0);
        when(adminSessionMapper.deleteExpired(any(LocalDateTime.class))).thenReturn(2);

        scheduler.purgeExpiredLogs();

        verify(adminAuditMapper, times(3)).deleteOlderThan(any(LocalDateTime.class), eq(BATCH_SIZE));
    }
}
