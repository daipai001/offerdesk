package com.offerdesk.module.user.ai.service;

import com.offerdesk.common.api.BizException;
import com.offerdesk.common.api.ErrorCode;
import com.offerdesk.module.user.account.domain.entity.UserEntity;
import com.offerdesk.module.user.account.mapper.UserMapper;
import org.springframework.stereotype.Service;

/**
 * 外部 AI 授权检查。
 * 用户未在「我的」明确开启外部 AI 前，解析/优化/解读只能使用本地规则。
 */
@Service
public class AiConsentService {

    private final UserMapper userMapper;

    public AiConsentService(UserMapper userMapper) {
        this.userMapper = userMapper;
    }

    public boolean enabled(long userId) {
        UserEntity user = userMapper.findById(userId);
        return user != null && Boolean.TRUE.equals(user.aiConsent);
    }

    public void requireEnabled(long userId) {
        if (!enabled(userId)) {
            throw new BizException(ErrorCode.AI_CONSENT_REQUIRED,
                    "尚未开启外部 AI 解析，请先在「我的 → 数据与隐私」中授权");
        }
    }
}
