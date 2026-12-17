package com.offerdesk.module.admin.auth.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.offerdesk.common.api.BizException;
import com.offerdesk.module.admin.admins.domain.entity.AdminUserEntity;
import com.offerdesk.module.admin.admins.mapper.AdminUserMapper;
import com.offerdesk.module.admin.audit.service.AdminAuditService;
import com.offerdesk.module.admin.auth.domain.vo.AdminLoginResult;
import com.offerdesk.module.admin.auth.domain.vo.AdminMfaSetupVO;
import com.offerdesk.module.admin.auth.domain.vo.AdminProfileVO;
import com.offerdesk.module.admin.auth.security.AdminContext;
import com.offerdesk.module.admin.auth.security.AdminTokenService;
import com.offerdesk.module.admin.auth.security.MfaSecretCipher;
import com.offerdesk.module.admin.auth.security.TotpService;
import com.offerdesk.module.admin.auth.service.impl.AdminAuthServiceImpl;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

@ExtendWith(MockitoExtension.class)
class AdminAuthServiceTest {

    private static final String PASSWORD = "secret-pass";
    private static final String PASSWORD_HASH = new BCryptPasswordEncoder().encode(PASSWORD);

    @Mock
    private AdminUserMapper adminUserMapper;
    @Mock
    private AdminTokenService adminTokenService;
    @Mock
    private AdminSessionService adminSessionService;
    @Mock
    private AdminAuditService adminAuditService;
    @Mock
    private TotpService totpService;
    @Mock
    private MfaSecretCipher mfaSecretCipher;
    @Mock
    private StringRedisTemplate redis;
    @Mock
    private ValueOperations<String, String> valueOps;

    private AdminAuthServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new AdminAuthServiceImpl(adminUserMapper, adminTokenService,
                adminSessionService, adminAuditService, totpService, mfaSecretCipher, redis);
    }

    @AfterEach
    void tearDown() {
        AdminContext.clear();
    }

    @Test
    void loginRejectsUnknownWrongDisabledAndLockedAccounts() {
        when(adminUserMapper.findByEmail("missing@test.local")).thenReturn(null);
        assertThrows(BizException.class,
                () -> service.login("missing@test.local", PASSWORD, "1.1.1.1"));

        AdminUserEntity disabled = admin("DISABLED");
        when(adminUserMapper.findByEmail("disabled@test.local")).thenReturn(disabled);
        assertThrows(BizException.class,
                () -> service.login("disabled@test.local", PASSWORD, "1.1.1.1"));

        AdminUserEntity locked = admin("ACTIVE");
        locked.lockedUntil = LocalDateTime.now(ZoneOffset.UTC).plusMinutes(5);
        when(adminUserMapper.findByEmail("locked@test.local")).thenReturn(locked);
        assertThrows(BizException.class,
                () -> service.login("locked@test.local", PASSWORD, "1.1.1.1"));

        AdminUserEntity active = admin("ACTIVE");
        when(adminUserMapper.findByEmail("active@test.local")).thenReturn(active);
        assertThrows(BizException.class,
                () -> service.login("active@test.local", "wrong-password", "1.1.1.1"));
        verify(adminUserMapper).markLoginFailure(eq(1L), eq(5), any(LocalDateTime.class));
        verify(adminAuditService).logAuth(isNull(), isNull(), eq("ADMIN_LOGIN"), eq("ADMIN"),
                isNull(), eq("FAILED"), anyMap(), eq("1.1.1.1"));
    }

    @Test
    void loginWithoutMfaIssuesSessionAndTokens() {
        AdminUserEntity admin = admin("ACTIVE");
        when(adminUserMapper.findByEmail("a@test.local")).thenReturn(admin);
        when(adminUserMapper.findRoleCodes(1L)).thenReturn(List.of("SUPER_ADMIN"));
        when(adminUserMapper.findPermissionCodes(1L)).thenReturn(List.of("admin.read"));
        when(adminSessionService.create(1L, "1.1.1.1"))
                .thenReturn(new AdminSessionService.Issued(3L, "refresh"));
        when(adminTokenService.issue(1L, "a@test.local", 3L))
                .thenReturn(new AdminTokenService.Issued("access", 7200));

        AdminLoginResult result = service.login("a@test.local", PASSWORD, "1.1.1.1");

        assertFalse(result.mfaRequired());
        assertNotNull(result.token());
        assertEquals("access", result.token().accessToken());
        assertEquals("refresh", result.refreshToken());
        assertEquals("1", result.profile().id());
        assertEquals(List.of("SUPER_ADMIN"), result.profile().roles());
        assertFalse(result.profile().mfaEnabled());
        verify(adminUserMapper).markLoginSuccess(eq(1L), any(LocalDateTime.class));
        verify(adminAuditService).logAuth(eq(1L), isNull(), eq("ADMIN_LOGIN"), eq("ADMIN"),
                eq(1L), eq("SUCCESS"), anyMap(), eq("1.1.1.1"));
    }

    @Test
    void loginWithMfaReturnsChallengeWithoutTokens() {
        AdminUserEntity admin = admin("ACTIVE");
        admin.mfaEnabled = true;
        when(adminUserMapper.findByEmail("a@test.local")).thenReturn(admin);
        when(adminTokenService.issueMfaTicket(1L))
                .thenReturn(new AdminTokenService.MfaTicket("ticket", "tid", 1L));
        when(redis.opsForValue()).thenReturn(valueOps);

        AdminLoginResult result = service.login("a@test.local", PASSWORD, "1.1.1.1");

        assertTrue(result.mfaRequired());
        assertEquals("ticket", result.mfaTicket());
        assertNull(result.token());
        assertNull(result.refreshToken());
        verify(valueOps).set("admin:mfa:ticket:tid", "1", Duration.ofSeconds(300));
        verify(adminSessionService, never()).create(anyLong(), anyString());
        verify(adminUserMapper, never()).markLoginSuccess(anyLong(), any());
    }

    @Test
    void loginIgnoresAuditFailure() {
        AdminUserEntity admin = admin("ACTIVE");
        when(adminUserMapper.findByEmail("a@test.local")).thenReturn(admin);
        when(adminUserMapper.findRoleCodes(1L)).thenReturn(List.of());
        when(adminUserMapper.findPermissionCodes(1L)).thenReturn(List.of());
        when(adminSessionService.create(1L, "1.1.1.1"))
                .thenReturn(new AdminSessionService.Issued(3L, "refresh"));
        when(adminTokenService.issue(1L, "a@test.local", 3L))
                .thenReturn(new AdminTokenService.Issued("access", 7200));
        doThrow(new RuntimeException("audit down")).when(adminAuditService)
                .logAuth(any(), any(), any(), any(), any(), any(), any(), any());

        AdminLoginResult result = service.login("a@test.local", PASSWORD, "1.1.1.1");

        assertEquals("access", result.token().accessToken());
    }

    @Test
    void verifyMfaConsumesTicketAndIssuesTokens() {
        AdminUserEntity admin = admin("ACTIVE");
        admin.mfaEnabled = true;
        admin.mfaSecretRef = "enc";
        when(adminTokenService.parseMfaTicket("ticket"))
                .thenReturn(new AdminTokenService.MfaTicket("ticket", "tid", 1L));
        when(adminUserMapper.findById(1L)).thenReturn(admin);
        when(mfaSecretCipher.decrypt("enc")).thenReturn("secret");
        when(totpService.verify("secret", "123456")).thenReturn(true);
        when(redis.delete("admin:mfa:ticket:tid")).thenReturn(true);
        when(adminUserMapper.findRoleCodes(1L)).thenReturn(List.of("SUPER_ADMIN"));
        when(adminUserMapper.findPermissionCodes(1L)).thenReturn(List.of("admin.read"));
        when(adminSessionService.create(1L, "1.1.1.1"))
                .thenReturn(new AdminSessionService.Issued(3L, "refresh"));
        when(adminTokenService.issue(1L, "a@test.local", 3L))
                .thenReturn(new AdminTokenService.Issued("access", 7200));

        AdminLoginResult result = service.verifyMfa("ticket", "123456", "1.1.1.1");

        assertFalse(result.mfaRequired());
        assertEquals("access", result.token().accessToken());
        assertTrue(result.profile().mfaEnabled());
        verify(adminUserMapper).markLoginSuccess(eq(1L), any(LocalDateTime.class));
        verify(adminAuditService).logAuth(eq(1L), isNull(), eq("ADMIN_LOGIN_MFA"), eq("ADMIN"),
                eq(1L), eq("SUCCESS"), anyMap(), eq("1.1.1.1"));
    }

    @Test
    void verifyMfaRejectsInvalidStatesAndWrongCode() {
        when(adminTokenService.parseMfaTicket("ticket"))
                .thenReturn(new AdminTokenService.MfaTicket("ticket", "tid", 1L));
        when(adminUserMapper.findById(1L)).thenReturn(null);
        assertThrows(BizException.class, () -> service.verifyMfa("ticket", "123456", "ip"));

        AdminUserEntity disabled = admin("DISABLED");
        when(adminUserMapper.findById(1L)).thenReturn(disabled);
        assertThrows(BizException.class, () -> service.verifyMfa("ticket", "123456", "ip"));

        AdminUserEntity locked = admin("ACTIVE");
        locked.lockedUntil = LocalDateTime.now(ZoneOffset.UTC).plusMinutes(5);
        when(adminUserMapper.findById(1L)).thenReturn(locked);
        assertThrows(BizException.class, () -> service.verifyMfa("ticket", "123456", "ip"));

        AdminUserEntity notEnabled = admin("ACTIVE");
        notEnabled.mfaEnabled = false;
        when(adminUserMapper.findById(1L)).thenReturn(notEnabled);
        assertThrows(BizException.class, () -> service.verifyMfa("ticket", "123456", "ip"));

        AdminUserEntity noSecret = admin("ACTIVE");
        noSecret.mfaEnabled = true;
        noSecret.mfaSecretRef = "enc";
        when(adminUserMapper.findById(1L)).thenReturn(noSecret);
        when(mfaSecretCipher.decrypt("enc")).thenReturn(null);
        assertThrows(BizException.class, () -> service.verifyMfa("ticket", "123456", "ip"));

        when(mfaSecretCipher.decrypt("enc")).thenReturn("secret");
        when(totpService.verify("secret", "123456")).thenReturn(false);
        assertThrows(BizException.class, () -> service.verifyMfa("ticket", "123456", "ip"));
        verify(adminUserMapper).markLoginFailure(eq(1L), eq(5), any(LocalDateTime.class));

        when(totpService.verify("secret", "123456")).thenReturn(true);
        when(redis.delete("admin:mfa:ticket:tid")).thenReturn(false);
        assertThrows(BizException.class, () -> service.verifyMfa("ticket", "123456", "ip"));
        verify(adminSessionService, never()).create(anyLong(), anyString());
    }

    @Test
    void refreshRotatesAndRejectsDisabledAccount() {
        when(adminSessionService.rotate("r1", "ip"))
                .thenReturn(new AdminSessionService.Rotated(3L, 1L, "r2"));
        AdminUserEntity admin = admin("ACTIVE");
        when(adminUserMapper.findById(1L)).thenReturn(admin);
        when(adminUserMapper.findRoleCodes(1L)).thenReturn(List.of("SUPER_ADMIN"));
        when(adminUserMapper.findPermissionCodes(1L)).thenReturn(List.of());
        when(adminTokenService.issue(1L, "a@test.local", 3L))
                .thenReturn(new AdminTokenService.Issued("access2", 7200));

        AdminLoginResult result = service.refresh("r1", "ip");

        assertEquals("access2", result.token().accessToken());
        assertEquals("r2", result.refreshToken());

        AdminUserEntity disabled = admin("DISABLED");
        when(adminSessionService.rotate("r2", "ip"))
                .thenReturn(new AdminSessionService.Rotated(4L, 1L, "r3"));
        when(adminUserMapper.findById(1L)).thenReturn(disabled);
        assertThrows(BizException.class, () -> service.refresh("r2", "ip"));
        verify(adminSessionService).revokeAll(1L);
        verify(adminAuditService).logAuth(eq(1L), isNull(), eq("ADMIN_TOKEN_REFRESH"), eq("ADMIN"),
                eq(1L), eq("FAILED"), anyMap(), eq("ip"));
    }

    @Test
    void logoutRevokesCurrentSessionAndAudits() {
        AdminContext.set(1L, 2L, "a@test.local", List.of("SUPER_ADMIN"), Set.of("admin.read"));

        service.logout("1.1.1.1");

        verify(adminSessionService).revoke(2L);
        verify(adminAuditService).logAuth(eq(1L), isNull(), eq("ADMIN_LOGOUT"), eq("ADMIN"),
                eq(1L), eq("SUCCESS"), anyMap(), eq("1.1.1.1"));
    }

    @Test
    void profileOfRequiresActiveAdmin() {
        AdminUserEntity admin = admin("ACTIVE");
        when(adminUserMapper.findById(1L)).thenReturn(admin);
        when(adminUserMapper.findRoleCodes(1L)).thenReturn(List.of("SUPER_ADMIN"));
        when(adminUserMapper.findPermissionCodes(1L)).thenReturn(List.of("admin.read"));

        AdminProfileVO profile = service.profileOf(1L);

        assertEquals("1", profile.id());
        assertEquals("a@test.local", profile.email());
        assertEquals(List.of("admin.read"), profile.permissions());

        when(adminUserMapper.findById(2L)).thenReturn(admin("DISABLED"));
        assertThrows(BizException.class, () -> service.profileOf(2L));
        when(adminUserMapper.findById(3L)).thenReturn(null);
        assertThrows(BizException.class, () -> service.profileOf(3L));
    }

    @Test
    void setupMfaStoresEncryptedSecret() {
        AdminContext.set(1L, 2L, "a@test.local", List.of("SUPER_ADMIN"), Set.of());
        AdminUserEntity admin = admin("ACTIVE");
        when(adminUserMapper.findById(1L)).thenReturn(admin);
        when(totpService.newSecret()).thenReturn("SECRET");
        when(mfaSecretCipher.encrypt("SECRET")).thenReturn("ENC");
        when(totpService.otpauthUrl("OfferDesk", "a@test.local", "SECRET"))
                .thenReturn("otpauth://totp/OfferDesk:a@test.local?secret=SECRET");
        when(redis.opsForValue()).thenReturn(valueOps);

        AdminMfaSetupVO setup = service.setupMfa();

        assertEquals("SECRET", setup.secret());
        assertTrue(setup.otpauthUrl().startsWith("otpauth://"));
        assertEquals(600, setup.expiresIn());
        verify(valueOps).set("admin:mfa:setup:1", "ENC", Duration.ofMinutes(10));

        admin.mfaEnabled = true;
        assertThrows(BizException.class, service::setupMfa);
    }

    @Test
    void enableMfaVerifiesCodeAndUpdatesAdmin() {
        AdminContext.set(1L, 2L, "a@test.local", List.of("SUPER_ADMIN"), Set.of());
        AdminUserEntity admin = admin("ACTIVE");
        AdminUserEntity enabled = admin("ACTIVE");
        enabled.mfaEnabled = true;
        when(adminUserMapper.findById(1L)).thenReturn(admin, enabled);
        when(adminUserMapper.findRoleCodes(1L)).thenReturn(List.of("SUPER_ADMIN"));
        when(adminUserMapper.findPermissionCodes(1L)).thenReturn(List.of("admin.read"));
        when(redis.opsForValue()).thenReturn(valueOps);
        when(valueOps.get("admin:mfa:setup:1")).thenReturn("STORED");
        when(mfaSecretCipher.decrypt("STORED")).thenReturn("SECRET");
        when(totpService.verify("SECRET", "123456")).thenReturn(true);
        when(mfaSecretCipher.encrypt("SECRET")).thenReturn("ENC2");

        AdminProfileVO profile = service.enableMfa("123456", "1.1.1.1");

        assertTrue(profile.mfaEnabled());
        verify(adminUserMapper).updateMfa(1L, true, "ENC2");
        verify(redis).delete("admin:mfa:setup:1");
        verify(adminAuditService).log(isNull(), eq("ADMIN_MFA_ENABLE"), eq("ADMIN"),
                eq(1L), eq("SUCCESS"), isNull(), eq("1.1.1.1"));
    }

    @Test
    void enableMfaRejectsAlreadyEnabledExpiredSecretAndWrongCode() {
        AdminContext.set(1L, 2L, "a@test.local", List.of("SUPER_ADMIN"), Set.of());
        AdminUserEntity admin = admin("ACTIVE");
        when(adminUserMapper.findById(1L)).thenReturn(admin);
        when(redis.opsForValue()).thenReturn(valueOps);

        admin.mfaEnabled = true;
        assertThrows(BizException.class, () -> service.enableMfa("123456", "ip"));

        admin.mfaEnabled = false;
        when(valueOps.get("admin:mfa:setup:1")).thenReturn(null);
        when(mfaSecretCipher.decrypt(null)).thenReturn(null);
        assertThrows(BizException.class, () -> service.enableMfa("123456", "ip"));

        when(mfaSecretCipher.decrypt(null)).thenReturn("SECRET");
        when(totpService.verify("SECRET", "000000")).thenReturn(false);
        assertThrows(BizException.class, () -> service.enableMfa("000000", "ip"));
        verify(adminUserMapper, never()).updateMfa(1L, true, "ENC2");
    }

    @Test
    void disableMfaVerifiesPasswordAndRevokesSessions() {
        AdminContext.set(1L, 2L, "a@test.local", List.of("SUPER_ADMIN"), Set.of());
        AdminUserEntity admin = admin("ACTIVE");
        admin.mfaEnabled = true;
        when(adminUserMapper.findById(1L)).thenReturn(admin);

        assertThrows(BizException.class, () -> service.disableMfa("wrong", "ip"));

        service.disableMfa(PASSWORD, "1.1.1.1");

        verify(adminUserMapper).updateMfa(1L, false, null);
        verify(adminSessionService).revokeAll(1L);
        verify(adminAuditService).log(isNull(), eq("ADMIN_MFA_DISABLE"), eq("ADMIN"),
                eq(1L), eq("SUCCESS"), eq(java.util.Map.of("self", true)), eq("1.1.1.1"));

        admin.mfaEnabled = false;
        assertThrows(BizException.class, () -> service.disableMfa(PASSWORD, "ip"));
    }

    private static AdminUserEntity admin(String status) {
        AdminUserEntity admin = new AdminUserEntity();
        admin.id = 1L;
        admin.email = "a@test.local";
        admin.displayName = "Admin";
        admin.passwordHash = PASSWORD_HASH;
        admin.status = status;
        admin.mfaEnabled = false;
        return admin;
    }
}
