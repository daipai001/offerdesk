package com.offerdesk.module.user.account.service;

import com.offerdesk.common.api.BizException;
import com.offerdesk.module.user.account.domain.entity.UserEntity;
import com.offerdesk.module.user.account.mapper.UserMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AccountWriteGuardTest {

    @Mock
    private UserMapper userMapper;

    @Test
    void activeUserIsWritableButCoolingOrMissingUserIsNot() {
        AccountWriteGuard guard = new AccountWriteGuard(userMapper);
        UserEntity active = new UserEntity();
        active.id = 1L;
        active.status = "ACTIVE";
        UserEntity cooling = new UserEntity();
        cooling.id = 2L;
        cooling.status = "PENDING_DELETE";
        when(userMapper.findById(1L)).thenReturn(active);
        when(userMapper.findById(2L)).thenReturn(cooling);

        assertTrue(guard.writable(1L));
        assertFalse(guard.writable(2L));
        assertFalse(guard.writable(3L));
        assertThrows(BizException.class, () -> guard.requireWritable(2L));
        assertThrows(BizException.class, () -> guard.requireExists(3L));
    }
}
