package com.offerdesk.module.admin.users.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.offerdesk.module.admin.audit.service.AdminAuditService;
import com.offerdesk.module.admin.auth.security.AdminContext;
import com.offerdesk.module.admin.requests.domain.entity.DeletionRowEntity;
import com.offerdesk.module.admin.requests.mapper.AdminDataRequestMapper;
import com.offerdesk.module.admin.users.domain.entity.UserRowEntity;
import com.offerdesk.module.admin.users.mapper.AdminUsersMapper;
import com.offerdesk.module.admin.users.service.impl.AdminUsersServiceImpl;
import com.offerdesk.module.user.account.mapper.UserMapper;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminUsersServiceImplTest {

    @Mock
    private AdminUsersMapper adminUsersMapper;
    @Mock
    private AdminDataRequestMapper adminDataRequestMapper;
    @Mock
    private UserMapper userMapper;
    @Mock
    private AdminAuditService adminAuditService;
    @Mock
    private ApplicationEventPublisher eventPublisher;

    private AdminUsersServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new AdminUsersServiceImpl(adminUsersMapper, adminDataRequestMapper, userMapper,
                adminAuditService, new ObjectMapper(), eventPublisher);
        AdminContext.set(1L, 1L, "ops@test.local", List.of("OPS_ADMIN"),
                Set.of("user.delete"));
    }

    @AfterEach
    void tearDown() {
        AdminContext.clear();
    }

    @Test
    void deletionTicketRemembersDisabledStatus() {
        UserRowEntity user = new UserRowEntity();
        user.id = 9L;
        user.status = "DISABLED";
        when(userMapper.lockById(9L)).thenReturn(9L);
        when(adminUsersMapper.findById(9L)).thenReturn(user);
        when(adminDataRequestMapper.findActiveDeletionId(9L)).thenReturn(null);
        when(adminDataRequestMapper.insertDeletion(any(DeletionRowEntity.class))).thenAnswer(invocation -> {
            DeletionRowEntity ticket = invocation.getArgument(0);
            ticket.id = 5L;
            return 1;
        });
        when(adminDataRequestMapper.findDeletionById(5L)).thenAnswer(invocation -> {
            DeletionRowEntity ticket = new DeletionRowEntity();
            ticket.id = 5L;
            ticket.userId = 9L;
            ticket.status = "COOLING";
            ticket.previousUserStatus = "DISABLED";
            ticket.purgeAt = LocalDateTime.now().plusDays(7);
            ticket.createdAt = LocalDateTime.now();
            return ticket;
        });

        service.createDeletion(9L, "test", "127.0.0.1");

        ArgumentCaptor<DeletionRowEntity> captor = ArgumentCaptor.forClass(DeletionRowEntity.class);
        verify(adminDataRequestMapper).insertDeletion(captor.capture());
        assertEquals("DISABLED", captor.getValue().previousUserStatus);
        verify(userMapper).updateDeletion(eq(9L), eq("PENDING_DELETE"), any());
        verify(adminAuditService).log(eq(9L), eq("USER_DELETION_CREATE"), eq("DELETION"),
                eq(5L), eq("SUCCESS"), any(), eq("127.0.0.1"));
    }
}
