package com.offerdesk.module.admin.auth.security;

import com.offerdesk.common.api.BizException;
import com.offerdesk.module.admin.admins.domain.entity.AdminUserEntity;
import com.offerdesk.module.admin.admins.mapper.AdminUserMapper;
import com.offerdesk.module.admin.audit.service.AdminAuditService;
import com.offerdesk.module.admin.auth.service.AdminSessionService;
import io.jsonwebtoken.Claims;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.method.HandlerMethod;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AdminAuthInterceptorTest {

    private AdminAuthInterceptor interceptor;
    private AdminUserMapper adminUserMapper;
    private AdminUserEntity admin;
    private HttpServletRequest request;
    private HandlerMethod sensitiveHandler;

    @BeforeEach
    void setUp() throws Exception {
        AdminTokenService tokenService = mock(AdminTokenService.class);
        adminUserMapper = mock(AdminUserMapper.class);
        AdminAuditService auditService = mock(AdminAuditService.class);
        AdminSessionService sessionService = mock(AdminSessionService.class);
        Claims claims = mock(Claims.class);
        when(claims.getSubject()).thenReturn("1");
        when(tokenService.parse(any())).thenReturn(claims);
        when(tokenService.sessionId(claims)).thenReturn(1L);
        when(sessionService.active(anyLong())).thenReturn(true);
        admin = new AdminUserEntity();
        admin.id = 1L;
        admin.email = "ops@example.com";
        admin.status = "ACTIVE";
        admin.mfaEnabled = false;
        when(adminUserMapper.findById(1L)).thenReturn(admin);
        when(adminUserMapper.findPermissionCodes(1L)).thenReturn(List.of(AdminPermissions.SETTINGS_UPDATE));
        when(adminUserMapper.findRoleCodes(1L)).thenReturn(List.of("OPS_ADMIN"));
        interceptor = new AdminAuthInterceptor(tokenService, adminUserMapper, auditService, sessionService);

        request = mock(HttpServletRequest.class);
        when(request.getMethod()).thenReturn("PATCH");
        when(request.getHeader("Authorization")).thenReturn("Bearer token");
        when(request.getRequestURI()).thenReturn("/admin/settings");
        sensitiveHandler = new HandlerMethod(new DummyController(),
                DummyController.class.getMethod("sensitive"));
    }

    @AfterEach
    void tearDown() {
        AdminContext.clear();
    }

    @Test
    void blocksHighRiskPermissionUntilMfaIsBound() {
        assertThrows(BizException.class,
                () -> interceptor.preHandle(request, mock(HttpServletResponse.class), sensitiveHandler));
    }

    @Test
    void allowsHighRiskPermissionAfterMfaIsBound() {
        admin.mfaEnabled = true;

        assertTrue(interceptor.preHandle(request, mock(HttpServletResponse.class), sensitiveHandler));
    }

    static class DummyController {
        @AdminPermission(AdminPermissions.SETTINGS_UPDATE)
        public void sensitive() {
        }
    }
}
