package com.offerdesk.module.user.notification.controller;

import com.offerdesk.common.api.ApiResponse;
import com.offerdesk.module.user.notification.config.WeChatSubscribeProperties;
import com.offerdesk.module.user.notification.domain.dto.NotificationConsentRequest;
import com.offerdesk.module.user.account.service.ConsentService;
import com.offerdesk.module.user.notification.domain.vo.NotificationConfigVO;
import com.offerdesk.module.user.notification.domain.vo.NotificationConsentVO;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 通知接口：订阅消息配置与微信授权上报。
 */
@RestController
@RequestMapping("/api/v1/notifications")
@SecurityRequirement(name = "bearerAuth")
public class NotificationController {

    private final ConsentService consentService;
    private final WeChatSubscribeProperties subscribeProperties;

    public NotificationController(ConsentService consentService,
            WeChatSubscribeProperties subscribeProperties) {
        this.consentService = consentService;
        this.subscribeProperties = subscribeProperties;
    }

    /** 前端读取模板 ID；未配置时 enabled=false，授权入口不展示。 */
    @GetMapping("/config")
    public ApiResponse<NotificationConfigVO> config() {
        return ApiResponse.ok(new NotificationConfigVO(
                subscribeProperties.isEnabled(),
                subscribeProperties.getTemplateId(),
                subscribeProperties.getPage()));
    }

    @PostMapping("/consent")
    public ApiResponse<NotificationConsentVO> consent(@Valid @RequestBody NotificationConsentRequest request) {
        return ApiResponse.ok(consentService.report(request));
    }
}
