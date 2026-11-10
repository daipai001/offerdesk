package com.offerdesk.module.user.career.service.impl;

import com.offerdesk.module.user.career.service.CareerFeedbackService;

import com.offerdesk.common.api.BizException;
import com.offerdesk.common.api.ErrorCode;
import com.offerdesk.common.web.RequestContext;
import com.offerdesk.module.user.career.domain.dto.CareerFeedbackRequest;
import com.offerdesk.module.user.career.domain.entity.CareerDirectionFeedbackEntity;
import com.offerdesk.module.user.career.domain.entity.CareerDirectionRow;
import com.offerdesk.module.user.career.mapper.CareerFeedbackMapper;
import com.offerdesk.module.user.career.mapper.CareerMarketMapper;
import com.offerdesk.module.user.career.domain.vo.CareerFeedbackVO;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.stereotype.Service;

/** 用户对方向的反馈：只保存在私人表，不进入公共岗位能力库。 */
@Service
public class CareerFeedbackServiceImpl implements CareerFeedbackService {

    private final CareerFeedbackMapper careerFeedbackMapper;
    private final CareerMarketMapper careerMarketMapper;

    public CareerFeedbackServiceImpl(CareerFeedbackMapper careerFeedbackMapper,
            CareerMarketMapper careerMarketMapper) {
        this.careerFeedbackMapper = careerFeedbackMapper;
        this.careerMarketMapper = careerMarketMapper;
    }

    public Map<String, String> feedbackByDirection(long userId) {
        Map<String, String> result = new LinkedHashMap<>();
        for (CareerDirectionFeedbackEntity feedback : careerFeedbackMapper.listByUser(userId)) {
            result.put(feedback.directionCode, feedback.feedback);
        }
        return result;
    }

    public CareerFeedbackVO save(CareerFeedbackRequest request) {
        long userId = RequestContext.requireUserId();
        if (request == null || request.directionCode() == null || request.directionCode().isBlank()) {
            throw new BizException(ErrorCode.INVALID_PARAM, "缺少方向编码");
        }
        String code = request.directionCode().trim().toUpperCase(java.util.Locale.ROOT);
        CareerDirectionRow direction = careerMarketMapper.findDirection(code);
        if (direction == null || direction.parentCode == null || direction.parentCode.isBlank()) {
            throw new BizException(ErrorCode.INVALID_PARAM, "方向不存在");
        }
        CareerDirectionFeedbackEntity entity = new CareerDirectionFeedbackEntity();
        entity.userId = userId;
        entity.directionCode = code;
        entity.feedback = request.feedback();
        entity.note = request.note() == null || request.note().isBlank()
                ? null : request.note().trim();
        careerFeedbackMapper.upsert(entity);
        return new CareerFeedbackVO(code, entity.feedback, entity.note);
    }
}
