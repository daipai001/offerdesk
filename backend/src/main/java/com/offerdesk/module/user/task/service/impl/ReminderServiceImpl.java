package com.offerdesk.module.user.task.service.impl;

import com.offerdesk.module.user.task.service.ReminderService;

import com.offerdesk.common.web.RequestContext;
import com.offerdesk.module.user.task.domain.dto.ReminderSettingsUpdateRequest;
import com.offerdesk.module.user.task.domain.entity.ReminderSettingsEntity;
import com.offerdesk.module.user.task.mapper.ReminderMapper;
import com.offerdesk.module.user.task.mapper.TaskMapper;
import com.offerdesk.module.user.task.service.ReminderEngine;
import com.offerdesk.module.user.task.domain.vo.ReminderSettingsVO;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.offerdesk.common.util.UserTime;
/**
 * 提醒规则服务：缺省字段不改，保存后立即生效。
 */
@Service
public class ReminderServiceImpl implements ReminderService {

    private final ReminderMapper reminderMapper;
    private final TaskMapper taskMapper;
    private final ReminderEngine reminderEngine;

    public ReminderServiceImpl(ReminderMapper reminderMapper, TaskMapper taskMapper,
            ReminderEngine reminderEngine) {
        this.reminderMapper = reminderMapper;
        this.taskMapper = taskMapper;
        this.reminderEngine = reminderEngine;
    }

    public ReminderSettingsVO get() {
        return toVO(findOrCreate(RequestContext.requireUserId()));
    }

    public void refreshForUser(long userId) {
        reminderEngine.runForUser(userId);
    }

    @Transactional
    public ReminderSettingsVO update(ReminderSettingsUpdateRequest request) {
        long userId = RequestContext.requireUserId();
        ReminderSettingsEntity settings = findOrCreate(userId);
        if (request.deadlineHours() != null) {
            settings.deadlineHours = request.deadlineHours();
        }
        if (request.silentDays() != null) {
            settings.silentDays = request.silentDays();
        }
        if (request.noResponseDays() != null) {
            settings.noResponseDays = request.noResponseDays();
        }
        if (request.thanksHours() != null) {
            settings.thanksHours = request.thanksHours();
        }
        if (request.reviewHour() != null) {
            settings.reviewHour = request.reviewHour();
        }
        if (request.dailyLimit() != null) {
            settings.dailyLimit = request.dailyLimit();
        }
        if (request.quiet() != null) {
            if (request.quiet().start() != null) {
                settings.quietStart = request.quiet().start();
            }
            if (request.quiet().end() != null) {
                settings.quietEnd = request.quiet().end();
            }
        }
        if (request.wechatEnabled() != null) {
            settings.wechatEnabled = request.wechatEnabled();
        }
        reminderMapper.update(settings);
        cancelDisabledTypes(userId, request);
        return toVO(reminderMapper.findByUser(userId));
    }

    /** 关闭某类提醒时，同步取消这类尚未完成的待办，避免继续出现。 */
    private void cancelDisabledTypes(long userId, ReminderSettingsUpdateRequest request) {
        if (request.deadlineHours() != null && request.deadlineHours() == 0) {
            taskMapper.cancelPendingByType(userId, "DEADLINE");
        }
        if (request.silentDays() != null && request.silentDays() == 0) {
            taskMapper.cancelPendingByType(userId, "SILENT_7D");
        }
        if (request.noResponseDays() != null && request.noResponseDays() == 0) {
            taskMapper.cancelPendingByType(userId, "NO_RESPONSE");
        }
        if (request.thanksHours() != null && request.thanksHours() == 0) {
            taskMapper.cancelPendingByType(userId, "THANKS");
        }
    }

    private ReminderSettingsEntity findOrCreate(long userId) {
        ReminderSettingsEntity settings = reminderMapper.findByUser(userId);
        if (settings == null) {
            try {
                reminderMapper.insertDefault(userId);
            } catch (DuplicateKeyException ex) {
                // 并发首次访问：另一个请求已经插入，直接重读即可。
            }
            settings = reminderMapper.findByUser(userId);
        }
        return settings;
    }

    private ReminderSettingsVO toVO(ReminderSettingsEntity settings) {
        return new ReminderSettingsVO(
                value(settings.deadlineHours, 48),
                value(settings.silentDays, 7),
                value(settings.noResponseDays, 21),
                value(settings.thanksHours, 2),
                value(settings.reviewHour, 9),
                value(settings.dailyLimit, 2),
                new ReminderSettingsVO.Quiet(value(settings.quietStart, 22), value(settings.quietEnd, 8)),
                Boolean.TRUE.equals(settings.wechatEnabled),
                true,
                toOffset(settings.updatedAt));
    }

    private int value(Integer value, int fallback) {
        return value == null ? fallback : value;
    }

    private OffsetDateTime toOffset(LocalDateTime value) {
        return value == null ? OffsetDateTime.now(UserTime.ZONE) : UserTime.toOffset(value);
    }
}
