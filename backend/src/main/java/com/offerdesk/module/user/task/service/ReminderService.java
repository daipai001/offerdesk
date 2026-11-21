package com.offerdesk.module.user.task.service;

import com.offerdesk.module.user.task.domain.dto.ReminderSettingsUpdateRequest;
import com.offerdesk.module.user.task.domain.vo.ReminderSettingsVO;

public interface ReminderService {

    ReminderSettingsVO get();
    ReminderSettingsVO update(ReminderSettingsUpdateRequest request);
    void refreshForUser(long userId);
}
