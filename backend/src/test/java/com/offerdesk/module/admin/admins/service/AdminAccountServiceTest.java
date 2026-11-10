package com.offerdesk.module.admin.admins.service;

import com.offerdesk.module.admin.admins.domain.dto.AdminCreateRequest;
import com.offerdesk.module.admin.admins.domain.dto.AdminUpdateRequest;
import com.offerdesk.module.admin.admins.domain.entity.AdminAccountRowEntity;
import com.offerdesk.module.admin.admins.domain.entity.AdminUserEntity;
import com.offerdesk.module.admin.admins.mapper.AdminAccountMapper;
import com.offerdesk.module.admin.admins.mapper.AdminUserMapper;
import com.offerdesk.module.admin.auth.security.AdminContext;
import com.offerdesk.common.api.BizException;
import com.offerdesk.common.api.ErrorCode;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.Mock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import com.offerdesk.module.admin.audit.service.AdminAuditService;
import com.offerdesk.module.admin.auth.service.AdminSessionService;
import com.offerdesk.module.admin.admins.service.impl.AdminAccountServiceImpl;

/**
 * 管理员账号写接口：口令规则、邮箱唯一性、自保护护栏与「禁用/重置口令即吊销会话」。
 */
@ExtendWith(MockitoExtension.class)
class AdminAccountServiceTest {

    private static final long SELF_ID = 1L;
    private static final long TARGET_ID = 2L;
    private static final String VALID_PASSWORD = "TestPass@2026x";

    @Mock
    private AdminAccountMapper adminAccountMapper;
    @Mock
    private AdminUserMapper adminUserMapper;
    @Mock
    private AdminSessionService adminSessionService;
    @Mock
    private AdminAuditService adminAuditService;

    private AdminAccountServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new AdminAccountServiceImpl(adminAccountMapper, adminUserMapper, adminSessionService,
                adminAuditService);
        AdminContext.set(SELF_ID, 10L, "ops@offerdesk.local", List.of("OPS_ADMIN"), Set.of("admin.manage"));
    }

    @AfterEach
    void tearDown() {
        AdminContext.clear();
    }

    @Test
    void createRejectsDuplicateEmail() {
        when(adminAccountMapper.findIdByEmail("dup@offerdesk.local")).thenReturn(5L);

        BizException ex = assertThrows(BizException.class, () -> service.create(
                new AdminCreateRequest("dup@offerdesk.local", "QA", VALID_PASSWORD, List.of("OPS_VIEWER"), null),
                "ip"));
        assertEquals(ErrorCode.DUPLICATE_RESOURCE, ex.errorCode());
        verify(adminAccountMapper, never()).insert(any());
    }

    @Test
    void createRejectsWeakPasswordAndUnknownRole() {
        assertEquals(ErrorCode.INVALID_PARAM, assertThrows(BizException.class, () -> service.create(
                new AdminCreateRequest("qa@offerdesk.local", "QA", "123456789012", List.of("OPS_VIEWER"), null),
                "ip")).errorCode());
        assertEquals(ErrorCode.INVALID_PARAM, assertThrows(BizException.class, () -> service.create(
                new AdminCreateRequest("qa@offerdesk.local", "QA", VALID_PASSWORD, List.of("SUPER_ADMIN"), null),
                "ip")).errorCode());
    }

    @Test
    void cannotChangeOwnRoleOrDisableSelf() {
        when(adminUserMapper.findById(SELF_ID)).thenReturn(admin(SELF_ID));
        when(adminUserMapper.findRoleCodes(SELF_ID)).thenReturn(List.of("OPS_ADMIN"));

        assertEquals(ErrorCode.ILLEGAL_TRANSITION, assertThrows(BizException.class, () -> service.update(
                SELF_ID, new AdminUpdateRequest(null, List.of("OPS_VIEWER"), null), "ip")).errorCode());
        assertEquals(ErrorCode.ILLEGAL_TRANSITION, assertThrows(BizException.class, () -> service.update(
                SELF_ID, new AdminUpdateRequest(null, null, "DISABLED"), "ip")).errorCode());
        assertEquals(ErrorCode.ILLEGAL_TRANSITION, assertThrows(BizException.class,
                () -> service.delete(SELF_ID, "ip")).errorCode());
    }

    @Test
    void disablingAnotherAdminRevokesItsSessions() {
        AdminUserEntity target = admin(TARGET_ID);
        when(adminUserMapper.findById(TARGET_ID)).thenReturn(target);
        when(adminUserMapper.findRoleCodes(TARGET_ID)).thenReturn(List.of("OPS_VIEWER"));
        when(adminAccountMapper.findRowById(TARGET_ID)).thenReturn(row(TARGET_ID, "OPS_VIEWER"));

        service.update(TARGET_ID, new AdminUpdateRequest(null, null, "DISABLED"), "ip");

        verify(adminAccountMapper).updateProfile(TARGET_ID, target.displayName, "DISABLED");
        verify(adminSessionService).revokeAll(TARGET_ID);
        verify(adminAuditService).log(isNull(), eq("ADMIN_UPDATE"), eq("ADMIN"), any(), eq("SUCCESS"),
                any(), anyString());
    }

    @Test
    void resettingPasswordRevokesSessionsAndHashesPassword() {
        when(adminUserMapper.findById(TARGET_ID)).thenReturn(admin(TARGET_ID));
        when(adminAccountMapper.findRowById(TARGET_ID)).thenReturn(row(TARGET_ID, "OPS_VIEWER"));

        service.resetPassword(TARGET_ID, VALID_PASSWORD, "ip");

        ArgumentCaptor<String> hash = ArgumentCaptor.forClass(String.class);
        verify(adminAccountMapper).resetPassword(eq(TARGET_ID), hash.capture());
        // 存的是 BCrypt 哈希，不是明文
        assertTrue(hash.getValue().startsWith("$2"));
        verify(adminSessionService).revokeAll(TARGET_ID);
    }

    @Test
    void deletingAnotherAdminSoftDeletesAndRevokes() {
        when(adminUserMapper.findById(TARGET_ID)).thenReturn(admin(TARGET_ID));
        when(adminUserMapper.findRoleCodes(TARGET_ID)).thenReturn(List.of("OPS_VIEWER"));
        when(adminAccountMapper.findRowById(TARGET_ID)).thenReturn(row(TARGET_ID, "OPS_VIEWER"));

        service.delete(TARGET_ID, "ip");

        verify(adminAccountMapper).softDelete(eq(TARGET_ID), any());
        verify(adminSessionService).revokeAll(TARGET_ID);
    }

    // ------------------------------------------------------------------

    private static AdminUserEntity admin(long id) {
        AdminUserEntity admin = new AdminUserEntity();
        admin.id = id;
        admin.email = id == SELF_ID ? "ops@offerdesk.local" : "target@offerdesk.local";
        admin.displayName = "管理员 " + id;
        admin.status = "ACTIVE";
        return admin;
    }

    private static AdminAccountRowEntity row(long id, String roles) {
        AdminAccountRowEntity row = new AdminAccountRowEntity();
        row.id = id;
        row.email = "target@offerdesk.local";
        row.displayName = "管理员 " + id;
        row.status = "DISABLED";
        row.roleCodes = roles;
        return row;
    }
}
