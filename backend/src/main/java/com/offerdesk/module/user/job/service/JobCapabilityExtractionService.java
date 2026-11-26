package com.offerdesk.module.user.job.service;

import com.offerdesk.common.web.RequestContext;
import com.offerdesk.module.user.job.domain.entity.JobCapabilityExtractionEntity;
import com.offerdesk.module.user.job.domain.entity.JobEntity;
import com.offerdesk.module.user.job.domain.entity.RequirementEntity;
import com.offerdesk.module.user.job.mapper.JobCapabilityExtractionMapper;
import com.offerdesk.module.user.job.mapper.JobMapper;
import com.offerdesk.module.user.job.mapper.RequirementMapper;
import com.offerdesk.module.user.job.support.RequirementSupport;
import com.offerdesk.module.user.job.domain.vo.JobCapabilityVO;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.offerdesk.module.user.career.service.CareerMarketService;

/**
 * 私人岗位能力抽取：把 job_requirements 归一成 capability_taxonomy 的能力 ID。
 *
 * <p>结果带 user_id / job_id / requirement_id，只属于用户自己的岗位；
 * 与公共 job_market_sample_capabilities 分开，注销时随用户数据删除。
 * 同一要求项可命中多个能力，但同一要求项 + 能力只保留一行。
 */
@Service
public class JobCapabilityExtractionService {

    private final RequirementMapper requirementMapper;
    private final JobCapabilityExtractionMapper extractionMapper;
    private final CareerMarketService careerMarketService;
    private final JobMapper jobMapper;

    public JobCapabilityExtractionService(RequirementMapper requirementMapper,
            JobCapabilityExtractionMapper extractionMapper,
            CareerMarketService careerMarketService,
            JobMapper jobMapper) {
        this.requirementMapper = requirementMapper;
        this.extractionMapper = extractionMapper;
        this.careerMarketService = careerMarketService;
        this.jobMapper = jobMapper;
    }

    @Transactional
    public void extract(long userId, long jobId) {
        List<RequirementEntity> requirements = requirementMapper.listByJob(userId, jobId);
        List<String> texts = requirements.stream()
                .map(item -> item.content == null ? "" : item.content)
                .toList();
        List<Map<Long, Integer>> matches = careerMarketService.matchCapabilitiesPerText(texts);
        String source = sourceOf(jobMapper.findById(userId, jobId));

        List<JobCapabilityExtractionEntity> rows = new ArrayList<>();
        for (int i = 0; i < requirements.size(); i++) {
            RequirementEntity requirement = requirements.get(i);
            int importance = requirement.weight != null && requirement.weight >= 3 ? 3 : 1;
            BigDecimal confidence = requirement.confidence == null
                    ? BigDecimal.valueOf(0.80) : requirement.confidence;
            List<Long> hits = new ArrayList<>(matches.get(i).keySet());
            if (hits.size() > 1 && RequirementSupport.isAlternative(requirement.content)) {
                importance = 1;
            }
            for (Long capabilityId : hits) {
                JobCapabilityExtractionEntity row = new JobCapabilityExtractionEntity();
                row.userId = userId;
                row.jobId = jobId;
                row.requirementId = requirement.id;
                row.capabilityId = capabilityId;
                row.importance = importance;
                row.confidence = confidence;
                row.source = source;
                rows.add(row);
            }
        }
        extractionMapper.deleteByJob(userId, jobId);
        if (!rows.isEmpty()) {
            extractionMapper.insertBatch(rows);
        }
    }

    public List<JobCapabilityVO> list(long userId, long jobId) {
        Map<String, JobCapabilityVO> merged = new java.util.LinkedHashMap<>();
        for (JobCapabilityExtractionEntity row : extractionMapper.listByJob(userId, jobId)) {
            JobCapabilityVO current = toVO(row);
            JobCapabilityVO existing = merged.get(current.code());
            if (existing == null || current.importance() > existing.importance()) {
                merged.put(current.code(), current);
            }
        }
        return List.copyOf(merged.values());
    }

    public List<JobCapabilityVO> currentJobCapabilities(long jobId) {
        return list(RequestContext.requireUserId(), jobId);
    }

    /** 解析引擎为 LLM 时，能力抽取来自 AI 解析后的要求项，来源应记为 AI，便于追溯。 */
    private static String sourceOf(JobEntity job) {
        if (job == null || job.parseEngine == null) {
            return "RULE";
        }
        String engine = job.parseEngine.trim().toUpperCase(Locale.ROOT);
        return "LLM".equals(engine) || "AI".equals(engine) ? "AI" : "RULE";
    }

    private JobCapabilityVO toVO(JobCapabilityExtractionEntity row) {
        return new JobCapabilityVO(row.code, row.name,
                row.importance == null ? 1 : row.importance,
                row.confidence,
                row.requirementId == null ? null : Long.toString(row.requirementId),
                row.requirementContent,
                row.source);
    }

}
