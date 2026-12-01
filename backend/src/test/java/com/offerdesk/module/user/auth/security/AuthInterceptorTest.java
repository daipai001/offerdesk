package com.offerdesk.module.user.auth.security;

import com.offerdesk.common.api.BizException;
import com.offerdesk.module.user.account.domain.entity.DeletionRequestEntity;
import com.offerdesk.module.user.account.domain.entity.UserEntity;
import com.offerdesk.module.user.account.mapper.DeletionMapper;
import com.offerdesk.module.user.account.mapper.UserMapper;
import io.jsonwebtoken.Claims;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AuthInterceptorTest {

    private AuthInterceptor interceptor;
    private HttpServletRequest request;

    @BeforeEach
    void setUp() {
        JwtService jwtService = mock(JwtService.class);
        UserMapper userMapper = mock(UserMapper.class);
        DeletionMapper deletionMapper = mock(DeletionMapper.class);
        Claims claims = mock(Claims.class);
        when(claims.getSubject()).thenReturn("9");
        when(jwtService.parseAccessToken(any())).thenReturn(claims);

        UserEntity user = new UserEntity();
        user.id = 9L;
        user.status = "PENDING_DELETE";
        when(userMapper.findById(9L)).thenReturn(user);
        DeletionRequestEntity ticket = new DeletionRequestEntity();
        ticket.status = "COOLING";
        when(deletionMapper.findLatest(9L)).thenReturn(ticket);

        interceptor = new AuthInterceptor(jwtService, userMapper, deletionMapper);
        request = mock(HttpServletRequest.class);
        when(request.getMethod()).thenReturn("GET");
        when(request.getHeader("Authorization")).thenReturn("Bearer token");
    }

    @AfterEach
    void tearDown() {
        com.offerdesk.common.web.RequestContext.clear();
    }

    @Test
    void coolingUserCanReadDeletionStatusAndExports() {
        when(request.getRequestURI()).thenReturn("/api/v1/me/reminder-settings");
        assertTrue(interceptor.preHandle(request, mock(HttpServletResponse.class), null));

        when(request.getRequestURI()).thenReturn("/api/v1/me");
        assertTrue(interceptor.preHandle(request, mock(HttpServletResponse.class), null));

        when(request.getRequestURI()).thenReturn("/api/v1/notifications/config");
        assertTrue(interceptor.preHandle(request, mock(HttpServletResponse.class), null));
    }

    @Test
    void coolingUserCannotWriteBusinessData() {
        when(request.getRequestURI()).thenReturn("/api/v1/jobs");
        assertThrows(BizException.class,
                () -> interceptor.preHandle(request, mock(HttpServletResponse.class), null));
    }

    @Test
    void coolingUserCanCancelDeletion() {
        when(request.getMethod()).thenReturn("POST");
        when(request.getRequestURI()).thenReturn("/api/v1/me/deletion/cancel");
        assertTrue(interceptor.preHandle(request, mock(HttpServletResponse.class), null));
    }
}
