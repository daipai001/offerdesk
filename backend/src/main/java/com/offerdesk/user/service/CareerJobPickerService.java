package com.offerdesk.user.service;

import com.offerdesk.common.api.BizException;
import com.offerdesk.common.api.ErrorCode;
import com.offerdesk.common.web.RequestContext;
import com.offerdesk.user.entity.CareerDirectionRow;
import com.offerdesk.user.entity.JobEntity;
import com.offerdesk.user.mapper.CareerMarketMapper;
import com.offerdesk.user.mapper.JobMapper;
import com.offerdesk.user.vo.CareerDirectionOptionVO;
import com.offerdesk.user.vo.CareerFamilyOptionVO;
import com.offerdesk.user.vo.CareerJobOptionVO;
import com.offerdesk.user.vo.CareerJobOptionsVO;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

/**
 * 用户选择匹配岗位时的三级选择器：职业大类 → 细分方向 → 具体岗位。
 *
 * <p>选择器只返回当前用户的岗位，不返回公共岗位库或其他用户的数据。
 * 岗位标题按公共库同一套规则归类，但分类结果只用于本次选择，不写回任何表。
 */
@Service
public class CareerJobPickerService {

    private static final int MAX_JOBS = 500;

    private final JobMapper jobMapper;
    private final CareerMarketMapper careerMarketMapper;
    private final CareerMarketService careerMarketService;

    public CareerJobPickerService(JobMapper jobMapper, CareerMarketMapper careerMarketMapper,
            CareerMarketService careerMarketService) {
        this.jobMapper = jobMapper;
        this.careerMarketMapper = careerMarketMapper;
        this.careerMarketService = careerMarketService;
    }

    public CareerJobOptionsVO options(String familyCode, String directionCode, String q) {
        long userId = RequestContext.requireUserId();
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
        if (directionFilter != null) {
            for (JobWithClassification item : classified) {
                if (directionFilter.equals(item.classification().directionCode())) {
                    jobOptions.add(toVO(item));
                }
            }
        } else if (familyFilter != null) {
            for (JobWithClassification item : classified) {
                if (familyFilter.equals(item.classification().familyCode())
                        && item.classification().directionCode() == null) {
                    jobOptions.add(toVO(item));
                }
            }
        }

        return new CareerJobOptionsVO(List.copyOf(families), List.copyOf(jobOptions),
                familyFilter, directionFilter, jobOptions.size());
    }

    private static CareerJobOptionVO toVO(JobWithClassification item) {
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
                "PARSED".equals(job.parseStatus));
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private record JobWithClassification(JobEntity job,
            CareerMarketService.JobClassification classification) {
    }
}
