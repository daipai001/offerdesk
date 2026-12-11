package com.offerdesk.module.admin.settings.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.offerdesk.common.api.BizException;
import com.offerdesk.common.security.SettingsSecretCipher;
import com.offerdesk.common.settings.domain.SystemSettingEntity;
import com.offerdesk.common.settings.mapper.SystemSettingsMapper;
import com.offerdesk.common.settings.service.SystemSettingsService;
import com.offerdesk.module.admin.audit.service.AdminAuditService;
import com.offerdesk.module.admin.auth.security.AdminContext;
import com.offerdesk.module.admin.settings.domain.dto.AdminSettingsPatch;
import com.offerdesk.module.admin.settings.domain.vo.AdminSettingsVO;
import com.offerdesk.module.admin.settings.mapper.AdminSettingsMapper;
import com.offerdesk.module.admin.settings.service.impl.AdminSettingsServiceImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminSettingsServiceTest {

    @Mock
    private SystemSettingsMapper systemSettingsMapper;
    @Mock
    private AdminSettingsMapper adminSettingsMapper;
    @Mock
    private AdminAuditService adminAuditService;
    @Mock
    private SystemSettingsService systemSettingsService;
    @Mock
    private SettingsSecretCipher settingsSecretCipher;
    @Mock
    private DatabaseBackupService databaseBackupService;

    private AdminSettingsServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new AdminSettingsServiceImpl(systemSettingsMapper, adminSettingsMapper,
                adminAuditService, new ObjectMapper(), systemSettingsService,
                settingsSecretCipher, databaseBackupService);
        AdminContext.set(1L, 2L, "admin@test.local", List.of("SUPER_ADMIN"),
                Set.of("settings.read", "settings.update"));
        lenient().when(systemSettingsService.modelRuntime()).thenReturn(
                new SystemSettingsService.ModelRuntime(
                        true, 30, "RULE", new BigDecimal("200"), "deepseek-chat",
                        "https://api.deepseek.com/v1", "", "ENV"));
    }

    @AfterEach
    void tearDown() {
        AdminContext.clear();
    }

    @Test
    void readReturnsDefaultsWhenNoSettingsExist() {
        when(systemSettingsMapper.findAll()).thenReturn(List.of());
        when(systemSettingsMapper.findValue(anyString())).thenReturn(null);

        AdminSettingsVO settings = service.read();

        assertTrue(settings.flags().externalParse());
        assertTrue(settings.flags().purgeJob());
        assertEquals(730, settings.retention().auditDays());
        assertEquals(30, settings.retention().analyzerDays());
        assertEquals(30, settings.retention().backupDays());
        assertTrue(settings.model().enabled());
    }

    @Test
    void patchFlagsWritesSectionAndAudit() {
        when(systemSettingsMapper.findAllForUpdate()).thenReturn(List.of(
                setting("feature.flags", "{}"),
                setting("model.config", "{}"),
                setting("retention.policy", "{}")));
        when(systemSettingsMapper.findAll()).thenReturn(List.of());
        when(systemSettingsMapper.findValue(anyString())).thenReturn(null);

        service.patch(new AdminSettingsPatch(
                new AdminSettingsPatch.Flags(false, null, null, null, null),
                null, null), "127.0.0.1");

        ArgumentCaptor<String> key = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> value = ArgumentCaptor.forClass(String.class);
        verify(adminSettingsMapper).upsert(key.capture(), value.capture(), eq(1L));
        assertEquals("feature.flags", key.getValue());
        assertTrue(value.getValue().contains("\"externalParse\":false"));
        verify(adminAuditService).log(eq(null), eq("SETTINGS_UPDATE"), eq("SETTINGS"),
                eq(null), eq("SUCCESS"), any(), eq("127.0.0.1"));
    }

    @Test
    void patchRejectsOutOfRangeBudget() {
        when(systemSettingsMapper.findAllForUpdate()).thenReturn(List.of(
                setting("feature.flags", "{}"),
                setting("model.config", "{}"),
                setting("retention.policy", "{}")));

        assertThrows(BizException.class, () -> service.patch(new AdminSettingsPatch(
                null,
                new AdminSettingsPatch.Model(null, null, null, null, null,
                        new BigDecimal("-1"), null, null),
                null), "127.0.0.1"));

        verify(adminSettingsMapper, never()).upsert(anyString(), anyString(), anyLong());
        verify(adminAuditService, never()).log(any(), anyString(), anyString(), any(), anyString(), any(), any());
    }

    @Test
    void actionRequiresExplicitConfirmation() {
        assertThrows(BizException.class,
                () -> service.action("PAUSE_PURGE_JOB", "wrong", "127.0.0.1"));
        verify(adminSettingsMapper, never()).upsert(anyString(), anyString(), anyLong());
    }

    @Test
    void actionPausesPurgeJob() {
        when(systemSettingsMapper.findAllForUpdate()).thenReturn(List.of(
                setting("feature.flags", "{}"),
                setting("model.config", "{}"),
                setting("retention.policy", "{}")));
        when(systemSettingsMapper.findAll()).thenReturn(List.of());
        when(systemSettingsMapper.findValue(anyString())).thenReturn(null);

        service.action("PAUSE_PURGE_JOB", "确认执行", "127.0.0.1");

        ArgumentCaptor<String> value = ArgumentCaptor.forClass(String.class);
        verify(adminSettingsMapper).upsert(eq("feature.flags"), value.capture(), eq(1L));
        assertTrue(value.getValue().contains("\"purgeJob\":false"));
        verify(adminAuditService).log(eq(null), eq("SETTINGS_ACTION"), eq("SETTINGS"),
                eq(null), eq("SUCCESS"), any(), eq("127.0.0.1"));
    }

    @Test
    void patchWithoutChangesDoesNotWrite() {
        when(systemSettingsMapper.findAllForUpdate()).thenReturn(List.of(
                setting("feature.flags", "{}"),
                setting("model.config", "{}"),
                setting("retention.policy", "{}")));
        when(systemSettingsMapper.findAll()).thenReturn(List.of());
        when(systemSettingsMapper.findValue(anyString())).thenReturn(null);

        service.patch(new AdminSettingsPatch(null, null, null), "127.0.0.1");

        verify(adminSettingsMapper, never()).upsert(anyString(), anyString(), anyLong());
        verify(adminAuditService, never()).log(any(), anyString(), anyString(), any(), anyString(), any(), any());
    }

    private static SystemSettingEntity setting(String key, String value) {
        SystemSettingEntity row = new SystemSettingEntity();
        row.settingKey = key;
        row.settingValue = value;
        return row;
    }
}
