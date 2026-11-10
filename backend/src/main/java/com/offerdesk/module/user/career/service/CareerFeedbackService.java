package com.offerdesk.module.user.career.service;

import com.offerdesk.module.user.career.domain.dto.CareerFeedbackRequest;
import com.offerdesk.module.user.career.domain.vo.CareerFeedbackVO;
import java.util.Map;

public interface CareerFeedbackService {

    Map<String, String> feedbackByDirection(long userId);
    CareerFeedbackVO save(CareerFeedbackRequest request);
}
