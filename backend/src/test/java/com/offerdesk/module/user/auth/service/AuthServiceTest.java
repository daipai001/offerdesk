package com.offerdesk.module.user.auth.service;

import com.offerdesk.module.user.account.domain.entity.UserEntity;
import com.offerdesk.common.integration.wechat.WeChatClient;
import com.offerdesk.module.user.account.mapper.UserMapper;
import com.offerdesk.module.user.auth.security.JwtService;
import com.offerdesk.module.user.auth.domain.vo.WechatProfilePreviewVO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.Test;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.Mock;
import org.springframework.core.env.Environment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import com.offerdesk.module.user.auth.service.impl.AuthServiceImpl;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private UserMapper userMapper;
    @Mock
    private JwtService jwtService;
    @Mock
    private WeChatClient weChatClient;
    @Mock
    private Environment environment;

    private AuthServiceImpl authService;

    @BeforeEach
    void setUp() {
        when(environment.getActiveProfiles()).thenReturn(new String[]{"test"});
        authService = new AuthServiceImpl(userMapper, jwtService, weChatClient, true, environment);
    }

    @Test
    void previewReturnsSavedProfileForExistingUser() {
        UserEntity user = new UserEntity();
        user.nickname = "张三";
        user.avatarUrl = "/media/avatars/9/a.png";
        when(userMapper.findByOpenid("mock_preview_code")).thenReturn(user);

        WechatProfilePreviewVO preview = authService.preview("preview_code");

        assertTrue(preview.exists());
        assertEquals("张三", preview.nickname());
        assertEquals("/media/avatars/9/a.png", preview.avatarUrl());
    }

    @Test
    void loginRejectsDisabledUser() {
        UserEntity user = new UserEntity();
        user.id = 9L;
        user.status = "DISABLED";
        user.agreementVersion = "v1";
        when(userMapper.findByOpenid("mock_disabled")).thenReturn(user);

        assertThrows(com.offerdesk.common.api.BizException.class,
                () -> authService.login("disabled", "v1"));
        verify(jwtService, never()).issue(9L);
    }

    @Test
    void previewDoesNotCreateUserWhenOpenidIsUnknown() {
        when(userMapper.findByOpenid("mock_new_code")).thenReturn(null);

        WechatProfilePreviewVO preview = authService.preview("new_code");

        assertFalse(preview.exists());
        assertNull(preview.nickname());
        assertNull(preview.avatarUrl());
    }
}
