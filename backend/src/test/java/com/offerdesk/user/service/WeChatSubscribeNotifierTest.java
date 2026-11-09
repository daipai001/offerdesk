package com.offerdesk.user.service;

import com.offerdesk.user.config.WeChatSubscribeProperties;
import com.offerdesk.user.support.integration.wechat.WeChatAccessTokenProvider;
import com.offerdesk.user.mapper.ConsentMapper;
import com.offerdesk.user.mapper.ReminderMapper;
import com.offerdesk.user.mapper.TaskMapper;
import com.offerdesk.user.mapper.UserMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.Test;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.Mock;
import org.springframework.data.redis.core.StringRedisTemplate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 微信订阅消息调度：任一开关关闭都要在查询待办之前短路，不做无谓的数据库扫描。
 */
@ExtendWith(MockitoExtension.class)
class WeChatSubscribeNotifierTest {

    @Mock
    private TaskMapper taskMapper;
    @Mock
    private UserMapper userMapper;
    @Mock
    private ConsentMapper consentMapper;
    @Mock
    private ReminderMapper reminderMapper;
    @Mock
    private StringRedisTemplate redis;
    @Mock
    private WeChatAccessTokenProvider tokenProvider;
    @Mock
    private WeChatSubscribeProperties properties;
    @Mock
    private SystemSettingsService systemSettingsService;

    private WeChatSubscribeNotifier notifier;

    @BeforeEach
    void setUp() {
        notifier = new WeChatSubscribeNotifier(taskMapper, userMapper, consentMapper, reminderMapper, redis,
                tokenProvider, properties, systemSettingsService, false);
    }

    @Test
    void pushSwitchOffSkipsDispatch() {
        when(systemSettingsService.wechatPushEnabled()).thenReturn(false);
        assertEquals(0, notifier.dispatchDue());
        verifyNoInteractions(taskMapper);
    }

    @Test
    void configSwitchOffSkipsDispatch() {
        when(systemSettingsService.wechatPushEnabled()).thenReturn(true);
        when(properties.isEnabled()).thenReturn(false);
        assertEquals(0, notifier.dispatchDue());
        verifyNoInteractions(taskMapper);
    }
}
