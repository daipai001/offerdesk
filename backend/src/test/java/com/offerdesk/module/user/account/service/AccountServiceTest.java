package com.offerdesk.module.user.account.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.offerdesk.common.api.BizException;
import com.offerdesk.common.ratelimit.RateLimitService;
import com.offerdesk.common.web.RequestContext;
import com.offerdesk.module.user.account.domain.dto.DeleteAccountRequest;
import com.offerdesk.module.user.account.domain.dto.DeletionStepUpRequest;
import com.offerdesk.module.user.account.domain.entity.DeletionRequestEntity;
import com.offerdesk.module.user.account.domain.entity.UserEntity;
import com.offerdesk.module.user.account.domain.vo.DeletionStatusVO;
import com.offerdesk.module.user.account.domain.vo.DeletionStepUpVO;
import com.offerdesk.module.user.account.mapper.DeletionMapper;
import com.offerdesk.module.user.account.mapper.UserMapper;
import com.offerdesk.module.user.account.service.impl.AccountServiceImpl;
import com.offerdesk.module.user.auth.security.JwtService;
import com.offerdesk.module.user.auth.security.TokenStore;
import com.offerdesk.module.user.auth.service.AuthService;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

@ExtendWith(MockitoExtension.class)
class AccountServiceTest {

    @Mock
    private DeletionMapper deletionMapper;
    @Mock
    private UserMapper userMapper;
    @Mock
    private PurgeService purgeService;
    @Mock
    private TokenStore tokenStore;
    @Mock
    private AuthService authService;
    @Mock
    private JwtService jwtService;
    @Mock
    private RateLimitService rateLimitService;
    @Mock
    private PlatformTransactionManager transactionManager;

    private AccountServiceImpl service;

    @BeforeEach
    void setUp() {
        lenient().when(transactionManager.getTransaction(any()))
                .thenReturn(new SimpleTransactionStatus());
        service = new AccountServiceImpl(deletionMapper, userMapper, purgeService, tokenStore,
                authService, jwtService, rateLimitService, transactionManager);
        RequestContext.setUserId(9L);
    }

    @AfterEach
    void tearDown() {
        RequestContext.clear();
    }

    @Test
    void statusReflectsCoolingRequestAndMissingUser() {
        when(deletionMapper.findLatest(9L)).thenReturn(null);
        when(userMapper.findById(9L)).thenReturn(user("ACTIVE"));
        DeletionStatusVO active = service.status();
        assertEquals("ACTIVE", active.status());
        assertFalse(active.exportAvailable());
        assertNull(active.requestedAt());

        DeletionRequestEntity cooling = cooling();
        when(deletionMapper.findLatest(9L)).thenReturn(cooling);
        DeletionStatusVO pending = service.status();
        assertEquals("PENDING_DELETE", pending.status());
        assertTrue(pending.exportAvailable());
        assertNotNull(pending.requestedAt());
        assertNotNull(pending.purgeAt());

        when(deletionMapper.findLatest(9L)).thenReturn(null);
        when(userMapper.findById(9L)).thenReturn(null);
        assertEquals("DELETED", service.status().status());
    }

    @Test
    void stepUpValidatesWechatIdentity() {
        when(userMapper.findById(9L)).thenReturn(null);
        assertThrows(BizException.class, () -> service.stepUp(new DeletionStepUpRequest("code")));

        UserEntity user = user("ACTIVE");
        user.openid = "openid-1";
        when(userMapper.findById(9L)).thenReturn(user);
        when(authService.resolveOpenid("code")).thenReturn("openid-2");
        assertThrows(BizException.class, () -> service.stepUp(new DeletionStepUpRequest("code")));

        when(authService.resolveOpenid("code")).thenReturn("openid-1");
        when(jwtService.issueDeletionToken(9L))
                .thenReturn(new JwtService.DeletionToken("step-token", 300));
        DeletionStepUpVO stepUp = service.stepUp(new DeletionStepUpRequest("code"));

        assertEquals("step-token", stepUp.token());
        assertEquals(300, stepUp.expiresIn());
        verify(rateLimitService, times(3))
                .checkUserStrict("account:delete-stepup", 9L, 5, Duration.ofMinutes(10));
    }

    @Test
    void requestValidatesConfirmTextTokenAndUser() {
        assertThrows(BizException.class,
                () -> service.request(new DeleteAccountRequest("wrong", "step", null)));

        when(jwtService.parseDeletionToken("step")).thenReturn(10L);
        assertThrows(BizException.class,
                () -> service.request(new DeleteAccountRequest(" 确认注销 ", "step", "reason")));

        when(jwtService.parseDeletionToken("step")).thenReturn(9L);
        when(userMapper.findById(9L)).thenReturn(null);
        assertThrows(BizException.class,
                () -> service.request(new DeleteAccountRequest("确认注销", "step", " ")));
        verify(deletionMapper, never()).insertImmediate(anyLong(), any(), any());
    }

    @Test
    void requestPurgesUserImmediatelyAndRevokesTokens() {
        when(jwtService.parseDeletionToken("step")).thenReturn(9L);
        when(userMapper.findById(9L)).thenReturn(user("ACTIVE"));

        DeletionStatusVO result = service.request(
                new DeleteAccountRequest(" 确认注销 ", "step", " 不再使用 "));

        assertEquals("DELETED", result.status());
        verify(deletionMapper).cancelOpen(eq(9L), any(LocalDateTime.class));
        verify(deletionMapper).insertImmediate(eq(9L), eq("不再使用"), any(LocalDateTime.class));
        verify(userMapper).updateDeletion(eq(9L), eq("PENDING_DELETE"), any(LocalDateTime.class));
        verify(purgeService).purgeUser(9L);
        verify(tokenStore).revokeAllForUser(9L);
    }

    @Test
    void requestRollsBackStateWhenPurgeFails() {
        when(jwtService.parseDeletionToken("step")).thenReturn(9L);
        when(userMapper.findById(9L)).thenReturn(user("ACTIVE"));
        doThrow(new RuntimeException("purge failed")).when(purgeService).purgeUser(9L);

        assertThrows(BizException.class,
                () -> service.request(new DeleteAccountRequest("确认注销", "step", "reason")));

        verify(deletionMapper, times(2)).cancelOpen(eq(9L), any(LocalDateTime.class));
        verify(userMapper).updateDeletion(eq(9L), eq("PENDING_DELETE"), any(LocalDateTime.class));
        verify(userMapper).updateDeletion(eq(9L), eq("ACTIVE"), isNull());
        verify(tokenStore, never()).revokeAllForUser(9L);
    }

    @Test
    void requestIgnoresTokenRevocationFailureAfterPurge() {
        when(jwtService.parseDeletionToken("step")).thenReturn(9L);
        when(userMapper.findById(9L)).thenReturn(user("ACTIVE"));
        when(tokenStore.revokeAllForUser(9L)).thenThrow(new RuntimeException("redis down"));

        DeletionStatusVO result = service.request(
                new DeleteAccountRequest("确认注销", "step", null));

        assertEquals("DELETED", result.status());
        verify(purgeService).purgeUser(9L);
    }

    @Test
    void cancelValidatesWindowAndHandlesRestoreFailure() {
        when(deletionMapper.findLatest(9L)).thenReturn(null);
        assertThrows(BizException.class, service::cancel);

        DeletionRequestEntity expired = cooling();
        expired.purgeAt = LocalDateTime.now(ZoneOffset.UTC).minusMinutes(1);
        when(deletionMapper.findLatest(9L)).thenReturn(expired);
        assertThrows(BizException.class, service::cancel);

        DeletionRequestEntity latest = cooling();
        when(deletionMapper.findLatest(9L)).thenReturn(latest);
        when(userMapper.restoreFromDeletion(eq(9L), eq(latest.purgeAt), eq("ACTIVE"))).thenReturn(0);
        assertThrows(BizException.class, service::cancel);
    }

    @Test
    void cancelRestoresDisabledAccountAndReturnsStatus() {
        DeletionRequestEntity latest = cooling();
        latest.previousUserStatus = "DISABLED";
        DeletionRequestEntity canceled = cooling();
        canceled.status = "CANCELED";
        when(deletionMapper.findLatest(9L)).thenReturn(latest, canceled);
        when(userMapper.restoreFromDeletion(9L, latest.purgeAt, "DISABLED")).thenReturn(1);
        when(userMapper.findById(9L)).thenReturn(user("DISABLED"));

        DeletionStatusVO status = service.cancel();

        assertEquals("DISABLED", status.status());
        assertFalse(status.exportAvailable());
        verify(deletionMapper).cancel(eq(latest.id), any(LocalDateTime.class));
    }

    private static UserEntity user(String status) {
        UserEntity user = new UserEntity();
        user.id = 9L;
        user.status = status;
        return user;
    }

    private static DeletionRequestEntity cooling() {
        DeletionRequestEntity row = new DeletionRequestEntity();
        row.id = 1L;
        row.userId = 9L;
        row.status = "COOLING";
        row.previousUserStatus = "ACTIVE";
        row.createdAt = LocalDateTime.now(ZoneOffset.UTC).minusDays(1);
        row.purgeAt = LocalDateTime.now(ZoneOffset.UTC).plusDays(6);
        return row;
    }
}
