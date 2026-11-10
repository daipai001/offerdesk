package com.offerdesk.module.user.application.service.impl;

import com.offerdesk.module.user.application.service.ReviewService;

import com.offerdesk.common.api.BizException;
import com.offerdesk.common.api.ErrorCode;
import com.offerdesk.common.web.RequestContext;
import com.offerdesk.module.user.application.domain.dto.ReviewCreateRequest;
import com.offerdesk.module.user.application.domain.entity.ApplicationEntity;
import com.offerdesk.module.user.application.domain.entity.ReviewEntity;
import com.offerdesk.module.user.application.mapper.ApplicationMapper;
import com.offerdesk.module.user.application.mapper.ReviewMapper;
import com.offerdesk.module.user.task.mapper.TaskMapper;
import com.offerdesk.module.user.application.domain.vo.ReviewListResponse;
import com.offerdesk.module.user.application.domain.vo.ReviewVO;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 复盘服务：追加原始复盘文本，并把对应 REVIEW 任务标记完成。
 */
@Service
public class ReviewServiceImpl implements ReviewService {

    private static final ZoneId USER_ZONE = ZoneId.of("Asia/Shanghai");

    private final ReviewMapper reviewMapper;
    private final ApplicationMapper applicationMapper;
    private final TaskMapper taskMapper;

    public ReviewServiceImpl(ReviewMapper reviewMapper, ApplicationMapper applicationMapper, TaskMapper taskMapper) {
        this.reviewMapper = reviewMapper;
        this.applicationMapper = applicationMapper;
        this.taskMapper = taskMapper;
    }

    @Transactional
    public ReviewVO create(long applicationId, ReviewCreateRequest request) {
        long userId = RequestContext.requireUserId();
        requireApplication(userId, applicationId);

        ReviewEntity review = new ReviewEntity();
        review.applicationId = applicationId;
        review.userId = userId;
        review.round = request.round().trim().toUpperCase(Locale.ROOT);
        review.rawText = request.rawText().trim();
        review.summary = null;
        reviewMapper.insert(review);

        taskMapper.completeLatestPendingByType(userId, applicationId, "REVIEW",
                LocalDateTime.now(ZoneOffset.UTC));
        return toVO(reviewMapper.listByApplication(userId, applicationId).get(0));
    }

    public ReviewListResponse list(long applicationId) {
        long userId = RequestContext.requireUserId();
        requireApplication(userId, applicationId);
        return new ReviewListResponse(reviewMapper.listByApplication(userId, applicationId)
                .stream().map(this::toVO).toList());
    }

    private ApplicationEntity requireApplication(long userId, long applicationId) {
        ApplicationEntity application = applicationMapper.findById(userId, applicationId);
        if (application == null) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        return application;
    }

    private ReviewVO toVO(ReviewEntity review) {
        return new ReviewVO(
                Long.toString(review.id),
                Long.toString(review.applicationId),
                review.round,
                review.rawText,
                null,
                toOffset(review.createdAt));
    }

    private OffsetDateTime toOffset(LocalDateTime value) {
        return value == null ? null
                : value.atOffset(ZoneOffset.UTC).atZoneSameInstant(USER_ZONE).toOffsetDateTime();
    }
}
