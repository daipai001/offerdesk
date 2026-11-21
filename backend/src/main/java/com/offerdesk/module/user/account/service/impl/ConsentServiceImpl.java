package com.offerdesk.module.user.account.service.impl;

import com.offerdesk.module.user.account.service.ConsentService;

import com.offerdesk.common.web.RequestContext;
import com.offerdesk.module.user.notification.domain.dto.NotificationConsentRequest;
import com.offerdesk.module.user.account.domain.entity.ConsentEntity;
import com.offerdesk.module.user.account.mapper.ConsentMapper;
import com.offerdesk.module.user.notification.domain.vo.NotificationConsentVO;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 订阅授权上报：只改授权状态，额度保留服务端原值；拒绝授权时额度归零。
 */
@Service
public class ConsentServiceImpl implements ConsentService {

    private final ConsentMapper consentMapper;

    /** 一次性订阅可以累积授权次数，最多保留 20 次，避免无限累加。 */
    private static final int MAX_QUOTA = 20;

    public ConsentServiceImpl(ConsentMapper consentMapper) {
        this.consentMapper = consentMapper;
    }

    @Transactional
    public NotificationConsentVO report(NotificationConsentRequest request) {
        long userId = RequestContext.requireUserId();
        String templateId = request.templateId().trim();
        String status = request.status().trim().toUpperCase();

        ConsentEntity existing = consentMapper.find(userId, templateId);
        boolean granted = "GRANTED".equals(status);
        LocalDateTime authorizedAt = granted ? LocalDateTime.now(ZoneOffset.UTC) : null;
        int currentQuota = existing != null && existing.quota != null ? existing.quota : 0;
        // 每次用户 accept 都会获得一次发送额度，拒绝则清零。
        int quota = granted ? Math.min(currentQuota + 1, MAX_QUOTA) : 0;

        if (existing == null) {
            try {
                consentMapper.insert(userId, templateId, status, quota, authorizedAt);
            } catch (DuplicateKeyException ex) {
                // 并发首次上报：另一个请求已插入，按更新处理即可。
                consentMapper.update(userId, templateId, status, quota, authorizedAt);
            }
        } else {
            consentMapper.update(userId, templateId, status, quota, authorizedAt);
        }

        ConsentEntity saved = consentMapper.find(userId, templateId);
        return new NotificationConsentVO("WECHAT", templateId,
                saved == null ? status : saved.status,
                saved == null || saved.quota == null ? 0 : saved.quota);
    }
}
