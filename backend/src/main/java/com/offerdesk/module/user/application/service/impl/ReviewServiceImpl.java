package com.offerdesk.module.user.application.service.impl;

import com.offerdesk.module.user.application.service.ReviewService;

import com.offerdesk.common.api.BizException;
import com.offerdesk.common.api.ErrorCode;
import com.offerdesk.common.web.RequestContext;
import com.offerdesk.module.user.application.domain.dto.ReviewCreateRequest;
import com.offerdesk.module.user.application.domain.dto.ReviewUpdateRequest;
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

import com.offerdesk.common.util.UserTime;
/**
 * 复盘服务：追加原始复盘文本，并把对应 REVIEW 任务标记完成。
 */
@Service
public class ReviewServiceImpl implements ReviewService {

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

    /** 编辑复盘原文；只允许本人，不改变来源投递。 */
    @Transactional
    public ReviewVO update(long reviewId, ReviewUpdateRequest request) {
        long userId = RequestContext.requireUserId();
        ReviewEntity review = reviewMapper.findById(userId, reviewId);
        if (review == null) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        review.round = request.round().trim().toUpperCase(Locale.ROOT);
        review.rawText = request.rawText().trim();
        if (reviewMapper.update(review) == 0) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        return toVO(reviewMapper.findById(userId, reviewId));
    }

    /** 删除复盘。 */
    @Transactional
    public void delete(long reviewId) {
        long userId = RequestContext.requireUserId();
        if (reviewMapper.delete(userId, reviewId) == 0) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
    }

    private ApplicationEntity requireApplication(long userId, long applicationId) {
        ApplicationEntity application = applicationMapper.findById(userId, applicationId);
        if (application == null) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        return application;
    }

    private ReviewVO toVO(ReviewEntity review) {
        return ReviewVO.of(review);
    }

}
