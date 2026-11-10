package com.offerdesk.module.admin.auth.service;

import com.offerdesk.module.admin.auth.domain.entity.AdminSessionEntity;
import com.offerdesk.module.admin.auth.mapper.AdminSessionMapper;
import com.offerdesk.common.api.BizException;
import com.offerdesk.common.api.ErrorCode;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.Mock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 管理端会话：refresh 只存哈希、每次刷新轮换、失效一律 401。
 */
@ExtendWith(MockitoExtension.class)
class AdminSessionServiceTest {

    @Mock
    private AdminSessionMapper adminSessionMapper;

    private AdminSessionService service;

    @BeforeEach
    void setUp() {
        service = new AdminSessionService(adminSessionMapper, 3600);
    }

    @Test
    void createStoresOnlyHash() {
        when(adminSessionMapper.insert(any(AdminSessionEntity.class))).thenAnswer(invocation -> {
            AdminSessionEntity entity = invocation.getArgument(0);
            entity.id = 42;
            return 1;
        });

        AdminSessionService.Issued issued = service.create(7L, "127.0.0.1");

        ArgumentCaptor<AdminSessionEntity> captor = ArgumentCaptor.forClass(AdminSessionEntity.class);
        verify(adminSessionMapper).insert(captor.capture());
        AdminSessionEntity saved = captor.getValue();
        assertEquals(7L, saved.adminId);
        assertEquals(64, saved.refreshHash.length());
        assertNotEquals(issued.refreshToken(), saved.refreshHash);
        assertEquals("127.0.0.1", saved.ip);
        assertTrue(saved.expiresAt.isAfter(LocalDateTime.now(ZoneOffset.UTC).plusMinutes(50)));
        assertEquals(42L, issued.sessionId());
    }

    @Test
    void rotateIssuesNewTokenWhenRefreshMatches() {
        AdminSessionEntity session = activeSession();
        when(adminSessionMapper.findByRefreshHash(anyString())).thenReturn(session);
        when(adminSessionMapper.rotateRefresh(eq(11L), anyString(), anyString(), any(LocalDateTime.class)))
                .thenReturn(1);

        AdminSessionService.Rotated rotated = service.rotate("old-token", "10.0.0.1");

        assertEquals(11L, rotated.sessionId());
        assertEquals(7L, rotated.adminId());
        assertNotEquals("old-token", rotated.refreshToken());
    }

    @Test
    void rotateRejectsReplayedToken() {
        AdminSessionEntity session = activeSession();
        when(adminSessionMapper.findByRefreshHash(anyString())).thenReturn(session);
        // 并发重放：另一个请求已经用掉这把 refresh
        when(adminSessionMapper.rotateRefresh(eq(11L), anyString(), anyString(), any(LocalDateTime.class)))
                .thenReturn(0);

        BizException ex = assertThrows(BizException.class, () -> service.rotate("old-token", "10.0.0.1"));
        assertEquals(ErrorCode.UNAUTHORIZED, ex.errorCode());
    }

    @Test
    void rotateRejectsRevokedOrExpiredSession() {
        AdminSessionEntity revoked = activeSession();
        revoked.revokedAt = LocalDateTime.now(ZoneOffset.UTC);
        when(adminSessionMapper.findByRefreshHash(anyString())).thenReturn(revoked);
        assertEquals(ErrorCode.UNAUTHORIZED,
                assertThrows(BizException.class, () -> service.rotate("token", "ip")).errorCode());

        AdminSessionEntity expired = activeSession();
        expired.expiresAt = LocalDateTime.now(ZoneOffset.UTC).minusMinutes(1);
        when(adminSessionMapper.findByRefreshHash(anyString())).thenReturn(expired);
        assertEquals(ErrorCode.UNAUTHORIZED,
                assertThrows(BizException.class, () -> service.rotate("token", "ip")).errorCode());
    }

    @Test
    void rotateRejectsUnknownToken() {
        when(adminSessionMapper.findByRefreshHash(anyString())).thenReturn(null);
        assertEquals(ErrorCode.UNAUTHORIZED,
                assertThrows(BizException.class, () -> service.rotate("token", "ip")).errorCode());
    }

    @Test
    void activeAndRevocationDelegateToMapper() {
        when(adminSessionMapper.countActive(eq(11L), any(LocalDateTime.class))).thenReturn(1);
        assertTrue(service.active(11L));
        when(adminSessionMapper.countActive(eq(12L), any(LocalDateTime.class))).thenReturn(0);
        assertFalse(service.active(12L));

        service.revoke(11L);
        verify(adminSessionMapper).revoke(eq(11L), any(LocalDateTime.class));
        service.revokeAll(7L);
        verify(adminSessionMapper).revokeAll(eq(7L), any(LocalDateTime.class));
    }

    private static AdminSessionEntity activeSession() {
        AdminSessionEntity session = new AdminSessionEntity();
        session.id = 11L;
        session.adminId = 7L;
        session.refreshHash = "x".repeat(64);
        session.expiresAt = LocalDateTime.now(ZoneOffset.UTC).plusDays(1);
        return session;
    }
}
