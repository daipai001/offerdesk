package com.offerdesk.module.user.career.service.impl;

import com.offerdesk.module.user.career.service.CareerJobPickerService;

import com.offerdesk.common.api.BizException;
import com.offerdesk.common.api.ErrorCode;
import com.offerdesk.common.web.RequestContext;
import com.offerdesk.module.user.career.domain.entity.CareerDirectionRow;
import com.offerdesk.module.user.job.domain.entity.JobEntity;
import com.offerdesk.module.user.career.mapper.CareerMarketMapper;
import com.offerdesk.module.user.job.mapper.JobMapper;
import com.offerdesk.module.user.career.domain.vo.CareerDirectionMatchVO;
import com.offerdesk.module.user.career.domain.vo.CareerDirectionOptionVO;
import com.offerdesk.module.user.career.domain.vo.CareerFamilyOptionVO;
import com.offerdesk.module.user.career.domain.vo.CareerJobOptionVO;
import com.offerdesk.module.user.career.domain.vo.CareerJobOptionsVO;
import com.offerdesk.module.user.career.domain.vo.CareerRecommendationVO;
import com.offerdesk.module.user.career.domain.vo.CareerRecommendedJobsVO;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import com.offerdesk.module.user.career.service.CareerDirectionMatchService;
import com.offerdesk.module.user.career.service.CareerJobRecommendationService;
import com.offerdesk.module.user.career.service.CareerMarketService;

/**
 * 用户选择匹配岗位时的三级选择器：职业大类 → 细分方向 → 具体岗位。
 *
 * <p>选择器只返回当前用户的岗位，不返回公共岗位库或其他用户的数据。
 * 岗位标题按公共库同一套规则归类，但分类结果只用于本次选择，不写回任何表。
 */
@Service
public class CareerJobPickerServiceImpl implements CareerJobPickerService {

    private static final int MAX_JOBS = 500;

    private final JobMapper jobMapper;
    private final CareerMarketMapper careerMarketMapper;
    private final CareerMarketService careerMarketService;
    private final CareerDirectionMatchService careerDirectionMatchService;
    private final CareerJobRecommendationService careerJobRecommendationService;

    public CareerJobPickerServiceImpl(JobMapper jobMapper, CareerMarketMapper careerMarketMapper,
            CareerMarketService careerMarketService,
            CareerDirectionMatchService careerDirectionMatchService,
            CareerJobRecommendationService careerJobRecommendationService) {
        this.jobMapper = jobMapper;
        this.careerMarketMapper = careerMarketMapper;
        this.careerMarketService = careerMarketService;
        this.careerDirectionMatchService = careerDirectionMatchService;
        this.careerJobRecommendationService = careerJobRecommendationService;
    }

    public CareerJobOptionsVO options(String familyCode, String directionCode, String q) {        long userId = RequestContext.requireUserId();
        String familyFilter = blankToNull(familyCode);
        String directionFilter = blankToNull(directionCode);
        String query = blankToNull(q);

        List<CareerDirectionRow> directions = careerMarketMapper.listDirections();
        Map<String, CareerDirectionRow> byCode = new LinkedHashMap<>();
        Map<String, List<CareerDirectionRow>> children = new LinkedHashMap<>();
        for (CareerDirectionRow row : directions) {
            byCode.put(row.code, row);
        }
        for (CareerDirectionRow row : directions) {
            if (row.parentCode != null && byCode.containsKey(row.parentCode)) {
                children.computeIfAbsent(row.parentCode, key -> new ArrayList<>()).add(row);
            }
        }

        if (directionFilter != null) {
            CareerDirectionRow direction = byCode.get(directionFilter);
            if (direction == null || direction.parentCode == null) {
                throw new BizException(ErrorCode.INVALID_PARAM, "岗位方向不存在");
            }
            familyFilter = direction.parentCode;
        } else if (familyFilter != null) {
            CareerDirectionRow family = byCode.get(familyFilter);
            if (family == null || family.parentCode != null) {
                throw new BizException(ErrorCode.INVALID_PARAM, "职业大类不存在");
            }
        }

        List<JobEntity> jobs = jobMapper.listForCareerPicker(userId, query, MAX_JOBS);
        Map<String, Integer> familyCounts = new LinkedHashMap<>();
        Map<String, Integer> pendingCounts = new LinkedHashMap<>();
        Map<String, Integer> directionCounts = new LinkedHashMap<>();
        List<JobWithClassification> classified = new ArrayList<>(jobs.size());
        for (JobEntity job : jobs) {
            CareerMarketService.JobClassification classification =
                    careerMarketService.classifyJob(job.title, job.jobFamily);
            classified.add(new JobWithClassification(job, classification));
            familyCounts.merge(classification.familyCode(), 1, Integer::sum);
            if (classification.directionCode() == null) {
                pendingCounts.merge(classification.familyCode(), 1, Integer::sum);
            } else {
                directionCounts.merge(classification.directionCode(), 1, Integer::sum);
            }
        }

        List<CareerFamilyOptionVO> families = new ArrayList<>();
        for (CareerDirectionRow family : directions) {
            if (family.parentCode != null) {
                continue;
            }
            List<CareerDirectionOptionVO> directionOptions = new ArrayList<>();
            for (CareerDirectionRow direction : children.getOrDefault(family.code, List.of())) {
                directionOptions.add(new CareerDirectionOptionVO(direction.code, direction.name,
                        directionCounts.getOrDefault(direction.code, 0)));
            }
            families.add(new CareerFamilyOptionVO(family.code, family.name,
                    familyCounts.getOrDefault(family.code, 0),
                    pendingCounts.getOrDefault(family.code, 0),
                    List.copyOf(directionOptions)));
        }

        List<CareerJobOptionVO> jobOptions = new ArrayList<>();
        Map<String, CareerJobRecommendationService.JobRecommendation> recommendations = Map.of();
        if (directionFilter != null) {
            CareerDirectionMatchVO directionMatch = careerDirectionMatchService.recommend(userId).items()
                    .stream().filter(item -> directionFilter.equals(item.directionCode()))
                    .findFirst().orElse(null);
            List<JobEntity> selected = new ArrayList<>();
            for (JobWithClassification item : classified) {
                if (directionFilter.equals(item.classification().directionCode())) {
                    selected.add(item.job());
                }
            }
            recommendations = careerJobRecommendationService.recommend(selected, directionMatch);
            for (JobWithClassification item : classified) {
                if (directionFilter.equals(item.classification().directionCode())) {
                    jobOptions.add(toVO(item, recommendations.get(Long.toString(item.job().id))));
                }
            }
            Map<String, CareerJobRecommendationService.JobRecommendation> labels = recommendations;
            jobOptions.sort(Comparator
                    .comparingInt((CareerJobOptionVO item) -> priority(
                            labels.get(item.id()) == null ? "" : labels.get(item.id()).label()))
                    .thenComparing(item -> item.matchScore() == null ? -1 : item.matchScore(),
                            Comparator.reverseOrder())
                    .thenComparing(CareerJobOptionVO::title));
        } else if (familyFilter != null) {
            for (JobWithClassification item : classified) {
                if (familyFilter.equals(item.classification().familyCode())
                        && item.classification().directionCode() == null) {
                    jobOptions.add(toVO(item, null));
                }
            }
        }

        return new CareerJobOptionsVO(List.copyOf(families), List.copyOf(jobOptions),
                familyFilter, directionFilter, jobOptions.size());
    }

    /** 单方向推荐岗位：复用三级选择器的分类和推荐动作。 */
    public CareerRecommendedJobsVO recommended(String directionCode) {
        String code = blankToNull(directionCode);
        if (code == null) {
            throw new BizException(ErrorCode.INVALID_PARAM, "缺少方向编码");
        }
        CareerDirectionRow direction = careerMarketMapper.findDirection(code);
        if (direction == null || direction.parentCode == null) {
            throw new BizException(ErrorCode.INVALID_PARAM, "方向不存在");
        }
        CareerJobOptionsVO options = options(null, code, null);
        return new CareerRecommendedJobsVO(direction.code, direction.name, options.jobs());
    }

    private static CareerJobOptionVO toVO(JobWithClassification item,
            CareerJobRecommendationService.JobRecommendation recommendation) {
        JobEntity job = item.job();
        CareerMarketService.JobClassification classification = item.classification();
        return new CareerJobOptionVO(
                Long.toString(job.id),
                job.title,
                job.company,
                job.city,
                job.salaryRange,
                job.matchScore,
                job.decision,
                job.parseStatus,
                classification.familyCode(),
                classification.directionCode(),
                classification.directionCode() == null,
                "PARSED".equals(job.parseStatus),
                recommendation == null ? null : recommendation.label(),
                recommendation == null ? null : recommendation.text(),
                recommendation == null ? null : recommendation.reason(),
                recommendation == null ? List.of() : recommendation.gaps());
    }

    private static int priority(String label) {
        return switch (label) {
            case "DIRECT" -> 0;
            case "NEED_REPORT" -> 1;
            case "NEED_EVIDENCE" -> 2;
            case "VERIFY" -> 3;
            default -> 4;
        };
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private record JobWithClassification(JobEntity job,
            CareerMarketService.JobClassification classification) {
    }
}
