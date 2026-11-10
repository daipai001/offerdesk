package com.offerdesk.module.user.application.service.impl;

import com.offerdesk.module.user.application.service.InterviewService;

import com.offerdesk.common.api.BizException;
import com.offerdesk.common.api.ErrorCode;
import com.offerdesk.common.web.RequestContext;
import com.offerdesk.module.user.application.domain.dto.InterviewCreateRequest;
import com.offerdesk.module.user.application.domain.dto.InterviewUpdateRequest;
import com.offerdesk.module.user.application.domain.entity.ApplicationEntity;
import com.offerdesk.module.user.application.domain.entity.InterviewEntity;
import com.offerdesk.module.user.application.mapper.ApplicationMapper;
import com.offerdesk.module.user.application.mapper.InterviewMapper;
import com.offerdesk.module.user.task.mapper.TaskMapper;
import com.offerdesk.module.user.application.domain.vo.InterviewListResponse;
import com.offerdesk.module.user.application.domain.vo.InterviewVO;
import com.offerdesk.module.user.task.domain.vo.ReminderSettingsVO;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.offerdesk.module.user.task.service.ReminderService;

/**
 * 面试服务：创建计划、改期、完成，并在首次完成时生成感谢信和复盘任务。
 */
@Service
public class InterviewServiceImpl implements InterviewService {

    private static final ZoneId USER_ZONE = ZoneId.of("Asia/Shanghai");

    private final InterviewMapper interviewMapper;
    private final ApplicationMapper applicationMapper;
    private final TaskMapper taskMapper;
    private final ReminderService reminderService;

    public InterviewServiceImpl(InterviewMapper interviewMapper, ApplicationMapper applicationMapper,
            TaskMapper taskMapper, ReminderService reminderService) {
        this.interviewMapper = interviewMapper;
        this.applicationMapper = applicationMapper;
        this.taskMapper = taskMapper;
        this.reminderService = reminderService;
    }

    @Transactional
    public InterviewVO create(long applicationId, InterviewCreateRequest request) {
        long userId = RequestContext.requireUserId();
        ApplicationEntity application = requireApplication(userId, applicationId);
        String round = request.round().trim().toUpperCase(Locale.ROOT);
        int seq = request.seq() == null ? interviewMapper.maxSeq(userId, applicationId, round) + 1
                : request.seq();

        InterviewEntity interview = new InterviewEntity();
        interview.applicationId = applicationId;
        interview.userId = userId;
        interview.round = round;
        interview.seq = seq;
        interview.scheduledAt = toUtc(request.scheduledAt());
        interview.result = "PENDING";
        interview.note = blankToNull(request.note());
        try {
            interviewMapper.insert(interview);
        } catch (DuplicateKeyException ex) {
            throw new BizException(ErrorCode.DUPLICATE_RESOURCE, "同轮同序号的面试已存在");
        }
        return toVO(interviewMapper.findById(userId, interview.id));
    }

    /**
     * 更新面试。已完成的面试不可再改时间或结果，只能补充备注。
     */
    @Transactional
    public InterviewVO update(long interviewId, InterviewUpdateRequest request) {
        long userId = RequestContext.requireUserId();
        InterviewEntity interview = requireInterview(userId, interviewId);
        boolean completing = request.completedAt() != null && interview.completedAt == null;

        if (interview.completedAt != null) {
            if (request.completedAt() != null || request.scheduledAt() != null || request.result() != null) {
                throw new BizException(ErrorCode.VERSION_CONFLICT, "已完成的面试不可再改结果");
            }
            if (request.note() != null) {
                interview.note = blankToNull(request.note());
                interviewMapper.update(interview);
            }
            return toVO(requireInterview(userId, interviewId));
        }

        if (request.scheduledAt() != null) {
            interview.scheduledAt = toUtc(request.scheduledAt());
        }
        if (request.completedAt() != null) {
            interview.completedAt = toUtc(request.completedAt());
        }
        if (request.result() != null) {
            interview.result = request.result().trim().toUpperCase(Locale.ROOT);
        }
        if (request.note() != null) {
            interview.note = blankToNull(request.note());
        }
        if (interviewMapper.update(interview) == 0) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }

        if (completing) {
            generateFollowUpTasks(userId, requireApplication(userId, interview.applicationId), interview);
        }
        return toVO(requireInterview(userId, interviewId));
    }

    public InterviewListResponse list(long applicationId) {
        long userId = RequestContext.requireUserId();
        requireApplication(userId, applicationId);
        return new InterviewListResponse(interviewMapper.listByApplication(userId, applicationId)
                .stream().map(this::toVO).toList());
    }

    /**
     * 面试完成时按用户提醒规则生成任务：感谢信在 N 小时后，复盘在次日设定整点。
     * 感谢信小时数为 0 表示关闭；同一场面试重复完成不会重复生成。
     */
    private void generateFollowUpTasks(long userId, ApplicationEntity application, InterviewEntity interview) {
        ReminderSettingsVO settings = reminderService.get();
        LocalDateTime completedAt = interview.completedAt;
        String baseKey = userId + ":INTERVIEW:" + interview.id;
        if (settings.thanksHours() > 0) {
            insertTask(userId, application, "THANKS",
                    completedAt.plusHours(settings.thanksHours()), baseKey + ":THANKS");
        }
        LocalDate completedDay = completedAt.atOffset(ZoneOffset.UTC)
                .atZoneSameInstant(USER_ZONE).toLocalDate();
        LocalDateTime reviewAt = completedDay.plusDays(1).atTime(settings.reviewHour(), 0)
                .atZone(USER_ZONE).withZoneSameInstant(ZoneOffset.UTC).toLocalDateTime();
        insertTask(userId, application, "REVIEW", reviewAt, baseKey + ":REVIEW");
    }

    private void insertTask(long userId, ApplicationEntity application, String type, LocalDateTime planAt,
            String idempotencyKey) {
        try {
            taskMapper.insertTask(userId, application.id, application.jobId, type, planAt, idempotencyKey);
        } catch (DuplicateKeyException ex) {
            // 任务已经生成过，不重复插入。
        }
    }

    private ApplicationEntity requireApplication(long userId, long applicationId) {
        ApplicationEntity application = applicationMapper.findById(userId, applicationId);
        if (application == null) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        return application;
    }

    private InterviewEntity requireInterview(long userId, long interviewId) {
        InterviewEntity interview = interviewMapper.findById(userId, interviewId);
        if (interview == null) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        return interview;
    }

    private InterviewVO toVO(InterviewEntity interview) {
        return new InterviewVO(
                Long.toString(interview.id),
                Long.toString(interview.applicationId),
                interview.round,
                interview.seq == null ? 1 : interview.seq,
                toOffset(interview.scheduledAt),
                toOffset(interview.completedAt),
                interview.result,
                interview.note);
    }

    private LocalDateTime toUtc(OffsetDateTime value) {
        return value == null ? null : value.withOffsetSameInstant(ZoneOffset.UTC).toLocalDateTime();
    }

    private OffsetDateTime toOffset(LocalDateTime value) {
        return value == null ? null
                : value.atOffset(ZoneOffset.UTC).atZoneSameInstant(USER_ZONE).toOffsetDateTime();
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
