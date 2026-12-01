package com.offerdesk.module.admin.requests.service;

import com.offerdesk.module.admin.audit.service.AdminAuditService;
import com.offerdesk.module.admin.auth.security.AdminContext;
import com.offerdesk.module.admin.requests.domain.entity.DeletionRowEntity;
import com.offerdesk.module.admin.requests.mapper.AdminDataRequestMapper;
import com.offerdesk.module.admin.requests.service.impl.AdminDataRequestServiceImpl;
import com.offerdesk.module.user.account.mapper.UserMapper;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminDataRequestServiceImplTest {

    @Mock
    private AdminDataRequestMapper adminDataRequestMapper;
    @Mock
    private AdminAuditService adminAuditService;
    @Mock
    private UserMapper userMapper;
    @Mock
    private ApplicationEventPublisher eventPublisher;
    @Mock
    private com.offerdesk.common.storage.FileStorage exportStorage;

    private AdminDataRequestServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new AdminDataRequestServiceImpl(adminDataRequestMapper, adminAuditService,
                userMapper, eventPublisher, exportStorage);
        AdminContext.set(1L, 1L, "ops@test.local", List.of("OPS_ADMIN"),
                Set.of("request.process"));
    }

    @AfterEach
    void tearDown() {
        AdminContext.clear();
    }

    @Test
    void cancelDeletionRestoresPreviousDisabledStatus() {
        LocalDateTime purgeAt = LocalDateTime.now().plusDays(7);
        DeletionRowEntity ticket = new DeletionRowEntity();
        ticket.id = 5L;
        ticket.userId = 9L;
        ticket.status = "COOLING";
        ticket.previousUserStatus = "DISABLED";
        ticket.purgeAt = purgeAt;
        when(adminDataRequestMapper.findDeletionById(5L)).thenReturn(ticket);
        when(adminDataRequestMapper.markDeletionCanceled(eq(5L), eq(1L), any())).thenReturn(1);
        when(userMapper.restoreFromDeletion(9L, purgeAt, "DISABLED")).thenReturn(1);

        var result = service.cancelDeletion(5L, "127.0.0.1");

        assertNotNull(result);
        verify(userMapper).restoreFromDeletion(9L, purgeAt, "DISABLED");
        verify(adminAuditService).log(eq(9L), eq("REQUEST_DELETION_CANCEL"), eq("DELETION"),
                eq(5L), eq("SUCCESS"), any(), eq("127.0.0.1"));
    }
}
