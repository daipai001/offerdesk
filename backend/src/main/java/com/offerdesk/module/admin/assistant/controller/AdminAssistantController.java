package com.offerdesk.module.admin.assistant.controller;

import com.offerdesk.common.api.ApiResponse;
import com.offerdesk.module.admin.assistant.domain.dto.AssistantChatRequest;
import com.offerdesk.module.admin.assistant.domain.vo.AssistantChatVO;
import com.offerdesk.module.admin.assistant.domain.vo.AssistantStatusVO;
import com.offerdesk.module.admin.assistant.service.AdminAssistantService;
import com.offerdesk.module.admin.auth.security.AdminPermission;
import com.offerdesk.module.admin.auth.security.AdminPermissions;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 管理端 AI 助手（单轮运营诊断）。
 *
 * <p>该入口只做解释，不触发任何写操作；权限 assistant.use 不要求 MFA，
 * 但 PARSE / MATCH / OVERVIEW 上下文仍分别校验 parse.read / match.read / user.read。</p>
 */
@RestController
@RequestMapping("/admin/assistant")
public class AdminAssistantController {

    private final AdminAssistantService adminAssistantService;

    public AdminAssistantController(AdminAssistantService adminAssistantService) {
        this.adminAssistantService = adminAssistantService;
    }

    @GetMapping("/status")
    @AdminPermission(AdminPermissions.ASSISTANT_USE)
    public ApiResponse<AssistantStatusVO> status() {
        return ApiResponse.ok(adminAssistantService.status());
    }

    @PostMapping("/chat")
    @AdminPermission(AdminPermissions.ASSISTANT_USE)
    public ApiResponse<AssistantChatVO> chat(@Valid @RequestBody AssistantChatRequest request,
            HttpServletRequest httpRequest) {
        return ApiResponse.ok(adminAssistantService.chat(request, httpRequest.getRemoteAddr()));
    }
}
