package com.offerdesk.module.user.application.service;

import com.offerdesk.module.user.application.domain.dto.ReviewCreateRequest;
import com.offerdesk.module.user.application.domain.dto.ReviewUpdateRequest;
import com.offerdesk.module.user.application.domain.vo.ReviewListResponse;
import com.offerdesk.module.user.application.domain.vo.ReviewVO;

public interface ReviewService {

    ReviewVO create(long applicationId, ReviewCreateRequest request);
    ReviewVO update(long reviewId, ReviewUpdateRequest request);
    void delete(long reviewId);
    ReviewListResponse list(long applicationId);
}
