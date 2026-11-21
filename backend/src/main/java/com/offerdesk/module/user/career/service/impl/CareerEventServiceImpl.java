package com.offerdesk.module.user.career.service.impl;

import com.offerdesk.module.user.career.service.CareerEventService;

import com.offerdesk.common.api.BizException;
import com.offerdesk.common.api.ErrorCode;
import com.offerdesk.common.web.RequestContext;
import com.offerdesk.module.user.career.domain.dto.CareerEventRequest;
import com.offerdesk.module.user.career.domain.entity.CareerEventEntity;
import com.offerdesk.module.user.job.domain.entity.JobEntity;
import com.offerdesk.module.user.career.mapper.CareerEventMapper;
import com.offerdesk.module.user.career.mapper.CareerMarketMapper;
import com.offerdesk.module.user.job.mapper.JobMapper;
import java.time.LocalDateTime;
import java.util.Locale;
import java.util.Set;
import org.springframework.stereotype.Service;
import com.offerdesk.module.user.career.service.CareerMarketService;

/** 记录职业方向漏斗事件；失败不影响主流程，由前端静默忽略。 */
@Service
public class CareerEventServiceImpl implements CareerEventService {

    private static final Set<String> EVENT_TYPES = Set.of(
            "CAREER_PAGE_VIEW",
            "DIRECTION_CAPABILITY_VIEW",
            "DIRECTION_JOB_CLICK",
            "DIRECTION_FEEDBACK",
            "JOB_PICKER_VIEW",
            "JOB_PICKER_FAMILY_SELECT",
            "JOB_PICKER_DIRECTION_SELECT",
            "RECOMMENDED_JOB_CLICK",
            "REPORT_GENERATE",
            "OPTIMIZE_START",
            "APPLICATION_CREATE");

    private final CareerEventMapper careerEventMapper;
    private final CareerMarketMapper careerMarketMapper;
    private final JobMapper jobMapper;
    private final CareerMarketService careerMarketService;

    public CareerEventServiceImpl(CareerEventMapper careerEventMapper,
            CareerMarketMapper careerMarketMapper, JobMapper jobMapper,
            CareerMarketService careerMarketService) {
        this.careerEventMapper = careerEventMapper;
        this.careerMarketMapper = careerMarketMapper;
        this.jobMapper = jobMapper;
        this.careerMarketService = careerMarketService;
    }

    public void track(CareerEventRequest request) {
        long userId = RequestContext.requireUserId();
        String eventType = request == null || request.eventType() == null
                ? "" : request.eventType().trim().toUpperCase(Locale.ROOT);
        if (!EVENT_TYPES.contains(eventType)) {
            throw new BizException(ErrorCode.INVALID_PARAM, "事件类型不合法");
        }
        String directionCode = null;
        if (request.directionCode() != null && !request.directionCode().isBlank()) {
            String code = request.directionCode().trim().toUpperCase(Locale.ROOT);
            if (careerMarketMapper.findDirection(code) != null) {
                directionCode = code;
            }
        }
        Long jobId = request.jobId();
        JobEntity job = null;
        if (jobId != null) {
            job = jobMapper.findById(userId, jobId);
            if (job == null) {
                jobId = null;
            }
        }
        if (directionCode == null && job != null) {
            directionCode = careerMarketService.classifyJob(job.title, job.jobFamily)
                    .directionCode();
        }
        CareerEventEntity entity = new CareerEventEntity();
        entity.userId = userId;
        entity.eventType = eventType;
        entity.directionCode = directionCode;
        entity.jobId = jobId;
        entity.source = request.source() == null || request.source().isBlank()
                ? "CAREER" : request.source().trim().toUpperCase(Locale.ROOT);
        if (entity.source.length() > 16) {
            entity.source = entity.source.substring(0, 16);
        }
        careerEventMapper.insert(entity);
    }

    public int purgeOlderThan(LocalDateTime cutoff, int batchSize) {
        return careerEventMapper.deleteOlderThan(cutoff, batchSize);
    }
}
