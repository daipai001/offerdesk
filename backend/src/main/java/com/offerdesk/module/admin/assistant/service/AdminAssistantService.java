package com.offerdesk.module.admin.assistant.service;

import com.offerdesk.module.admin.assistant.domain.dto.AssistantChatRequest;
import com.offerdesk.module.admin.assistant.domain.vo.AssistantChatVO;
import com.offerdesk.module.admin.assistant.domain.vo.AssistantStatusVO;

public interface AdminAssistantService {

    AssistantStatusVO status();

    AssistantChatVO chat(AssistantChatRequest request, String ip);
}
