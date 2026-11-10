package com.offerdesk.module.user.account.service;

import com.offerdesk.module.user.notification.domain.dto.NotificationConsentRequest;
import com.offerdesk.module.user.notification.domain.vo.NotificationConsentVO;

public interface ConsentService {

    NotificationConsentVO report(NotificationConsentRequest request);
}
