package com.offerdesk.module.user.auth.security;

import com.offerdesk.common.api.BizException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class JwtServiceTest {

    private TokenStore tokenStore;
    private JwtService jwtService;

    @BeforeEach
    void setUp() {
        tokenStore = mock(TokenStore.class);
        jwtService = new JwtService("test-secret-that-is-longer-than-32-bytes-1234567890",
                3600, 86400, tokenStore);
    }

    @Test
    void issuesAccessAndRefreshTokens() {
        JwtService.TokenPair pair = jwtService.issue(7L);

        assertEquals("7", jwtService.parseAccessToken(pair.accessToken()).getSubject());
        assertEquals(3600, pair.expiresIn());
        verify(tokenStore).saveRefresh(anyString(), eq(7L), eq(86400L));
        assertThrows(BizException.class, () -> jwtService.parseAccessToken(pair.refreshToken()));
    }

    @Test
    void readsRefreshSubjectWithoutConsumingToken() {
        JwtService.TokenPair pair = jwtService.issue(7L);

        assertEquals(7L, jwtService.refreshSubject(pair.refreshToken()));
        verify(tokenStore, never()).consumeRefresh(anyString());
    }

    @Test
    void rotatesRefreshTokenOnlyOnce() {
        JwtService.TokenPair first = jwtService.issue(7L);
        when(tokenStore.consumeRefresh(anyString())).thenReturn(true);

        JwtService.TokenPair second = jwtService.rotate(first.refreshToken());

        assertNotEquals(first.refreshToken(), second.refreshToken());
        assertEquals("7", jwtService.parseAccessToken(second.accessToken()).getSubject());
    }

    @Test
    void rejectsReplayedRefreshToken() {
        JwtService.TokenPair pair = jwtService.issue(7L);
        when(tokenStore.consumeRefresh(anyString())).thenReturn(false);

        assertThrows(BizException.class, () -> jwtService.rotate(pair.refreshToken()));
    }

    @Test
    void deletionTokenIsTypedAndCannotBeUsedAsAccessToken() {
        JwtService.DeletionToken token = jwtService.issueDeletionToken(7L);

        assertEquals(7L, jwtService.parseDeletionToken(token.token()));
        assertThrows(BizException.class, () -> jwtService.parseAccessToken(token.token()));
        JwtService.TokenPair pair = jwtService.issue(7L);
        assertThrows(BizException.class, () -> jwtService.parseDeletionToken(pair.accessToken()));
    }

    @Test
    void rejectsShortSecret() {
        assertThrows(IllegalStateException.class,
                () -> new JwtService("too-short", 3600, 86400, tokenStore));
    }
}
