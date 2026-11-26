package com.offerdesk.module.user.career.service.impl;

import com.offerdesk.module.user.career.service.CareerDirectionMatchService;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.offerdesk.common.web.RequestContext;
import com.offerdesk.module.user.application.domain.entity.ApplicationEntity;
import com.offerdesk.module.user.career.domain.entity.CareerDirectionRow;
import com.offerdesk.module.user.job.domain.entity.JobEntity;
import com.offerdesk.module.user.account.domain.entity.UserProfileEntity;
import com.offerdesk.module.user.application.mapper.ApplicationMapper;
import com.offerdesk.module.user.career.mapper.CareerMarketMapper;
import com.offerdesk.module.user.job.mapper.JobMapper;
import com.offerdesk.module.user.account.mapper.UserProfileMapper;
import com.offerdesk.module.user.job.support.CitySupport;
import com.offerdesk.module.user.job.support.JobFamilySupport;
import com.offerdesk.module.user.match.support.SalaryParser;
import com.offerdesk.module.user.career.domain.vo.CareerCapabilitySet;
import com.offerdesk.module.user.career.domain.vo.CareerCapabilityStat;
import com.offerdesk.module.user.career.config.CareerRuleProperties;
import com.offerdesk.module.user.career.domain.vo.CareerDirectionMatchVO;
import com.offerdesk.module.user.career.domain.vo.CareerGapVO;
import com.offerdesk.module.user.career.domain.vo.CareerNeighborVO;
import com.offerdesk.module.user.career.domain.vo.CareerRecommendationVO;
import com.offerdesk.module.user.career.domain.vo.CareerWeeklyActionVO;
import com.offerdesk.module.user.capability.domain.vo.UserCapabilityProfileVO;
import com.offerdesk.module.user.capability.domain.vo.UserCapabilityVO;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import com.offerdesk.module.user.capability.service.UserCapabilityProfileService;
import com.offerdesk.module.user.career.service.CareerFeedbackService;
import com.offerdesk.module.user.career.service.CareerMarketQueryService;
import com.offerdesk.module.user.career.service.CareerMarketService;

/**
 * 方向匹配引擎：规则计算，AI 不参与最终分数。
 *
 * <p>分数由三部分组成：能力覆盖 65%、偏好匹配 20%、行为反馈 15%。
 * 偏好包含目标岗位族、城市、薪资和职级；公共统计不足时使用职业大类基线，
 * 此时会标记 accumulating=true，不把基线伪装成真实大众统计。
 */
@Service
public class CareerDirectionMatchServiceImpl implements CareerDirectionMatchService {

    private static final Logger log = LoggerFactory.getLogger(CareerDirectionMatchService.class);
    private static final int MAX_APPLICATIONS = 500;
    private static final int MAX_GAPS = 6;
    private static final int MAX_NEIGHBORS = 3;
    private static final Set<String> PROGRESSED_STATUSES = Set.of(
            "VIEWED", "ASSESSMENT", "TECH1", "TECH2", "HR", "OFFER", "ACCEPTED");

    private final CareerMarketMapper careerMarketMapper;
    private final CareerMarketQueryService careerMarketQueryService;
    private final CareerMarketService careerMarketService;
    private final UserCapabilityProfileService userCapabilityProfileService;
    private final UserProfileMapper userProfileMapper;
    private final ApplicationMapper applicationMapper;
    private final JobMapper jobMapper;
    private final JobFamilySupport jobFamilySupport;
    private final CareerFeedbackService careerFeedbackService;
    private final ObjectMapper objectMapper;
    private final CareerRuleProperties careerRuleProperties;

    public CareerDirectionMatchServiceImpl(CareerMarketMapper careerMarketMapper,
            CareerMarketQueryService careerMarketQueryService,
            CareerMarketService careerMarketService,
            UserCapabilityProfileService userCapabilityProfileService,
            UserProfileMapper userProfileMapper,
            ApplicationMapper applicationMapper,
            JobMapper jobMapper,
            JobFamilySupport jobFamilySupport,
            CareerFeedbackService careerFeedbackService,
            ObjectMapper objectMapper,
            CareerRuleProperties careerRuleProperties) {
        this.careerMarketMapper = careerMarketMapper;
        this.careerMarketQueryService = careerMarketQueryService;
        this.careerMarketService = careerMarketService;
        this.userCapabilityProfileService = userCapabilityProfileService;
        this.userProfileMapper = userProfileMapper;
        this.applicationMapper = applicationMapper;
        this.jobMapper = jobMapper;
        this.jobFamilySupport = jobFamilySupport;
        this.careerFeedbackService = careerFeedbackService;
        this.objectMapper = objectMapper;
        this.careerRuleProperties = careerRuleProperties;
    }

    public CareerRecommendationVO recommend() {
        long userId = RequestContext.requireUserId();
        return recommend(userId);
    }

    public CareerRecommendationVO recommend(long userId) {
        UserCapabilityProfileVO profile = userCapabilityProfileService.profile(userId);
        UserProfileEntity preference = userProfileMapper.findByUser(userId);
        List<String> targetFamilies = preference == null ? List.of()
                : readStringList(preference.targetFamilies);
        List<String> targetCities = preference == null ? List.of()
                : readStringList(preference.targetCities);
        String expectedSalary = preference == null ? null : preference.expectedSalary;
        String userSeniority = preference == null ? null : preference.seniority;

        Map<String, DirectionBehavior> behavior = behavior(userId);
        Map<String, List<ClassifiedJob>> jobsByDirection = userJobsByDirection(userId);
        Map<String, String> feedback = careerFeedbackService.feedbackByDirection(userId);

        List<CareerDirectionRow> directions = careerMarketMapper.listDirections();
        Map<String, CareerDirectionRow> byCode = new LinkedHashMap<>();
        for (CareerDirectionRow row : directions) {
            byCode.put(row.code, row);
        }

        List<ScoredDirection> scored = new ArrayList<>();
        Map<String, Set<String>> capabilityCodes = new LinkedHashMap<>();
        for (CareerDirectionRow direction : directions) {
            if (direction.parentCode == null || direction.parentCode.isBlank()) {
                continue;
            }
            CareerDirectionRow family = byCode.get(direction.parentCode);
            if (family == null) {
                continue;
            }
            CareerCapabilitySet set = careerMarketQueryService.resolve(null, family.code, direction.code);
            List<ClassifiedJob> directionJobs = jobsByDirection.getOrDefault(direction.code, List.of());
            ScoredDirection item = score(profile, preference, targetFamilies, targetCities,
                    expectedSalary, userSeniority, family, direction, set,
                    behavior.getOrDefault(direction.code, DirectionBehavior.EMPTY),
                    directionJobs, feedback.get(direction.code));
            scored.add(item);
            capabilityCodes.put(direction.code, item.capabilityCodes());
        }
        scored.sort(Comparator.comparingInt(ScoredDirection::score).reversed()
                .thenComparing(ScoredDirection::coverage, Comparator.reverseOrder())
                .thenComparing(item -> item.direction().name));

        List<CareerDirectionMatchVO> items = new ArrayList<>(scored.size());
        for (int i = 0; i < scored.size(); i++) {
            ScoredDirection item = scored.get(i);
            String category = category(item, i);
            items.add(new CareerDirectionMatchVO(
                    item.direction().code,
                    item.direction().name,
                    item.family().code,
                    item.family().name,
                    category,
                    categoryLabel(category),
                    item.score(),
                    item.confidence(),
                    confidenceLabel(item.confidence()),
                    item.capabilityMode(),
                    item.accumulating(),
                    item.coreCovered(),
                    item.coreTotal(),
                    item.importantCovered(),
                    item.importantTotal(),
                    item.userJobCount(),
                    item.feedback(),
                    item.reasons(),
                    item.strengths(),
                    item.gaps(),
                    neighbors(item, scored, capabilityCodes)));
        }
        boolean evidenceReady = profile.itemCount() > 0 && !profile.capabilities().isEmpty();
        return new CareerRecommendationVO(profile.resumeName(), profile.itemCount(),
                profile.evidenceCount(), evidenceReady, List.copyOf(items),
                weeklyActions(scored, items));
    }

    private ScoredDirection score(UserCapabilityProfileVO profile, UserProfileEntity preference,
            List<String> targetFamilies, List<String> targetCities, String expectedSalary,
            String userSeniority, CareerDirectionRow family, CareerDirectionRow direction,
            CareerCapabilitySet set, DirectionBehavior behavior, List<ClassifiedJob> directionJobs,
            String feedback) {
        Map<String, UserCapabilityVO> userCapabilities = new HashMap<>();
        for (UserCapabilityVO capability : profile.capabilities()) {
            userCapabilities.put(capability.code(), capability);
        }

        List<CareerCapabilityStat> core = new ArrayList<>();
        List<CareerCapabilityStat> important = new ArrayList<>();
        Set<String> capabilityCodes = new HashSet<>();
        for (CareerCapabilityStat capability : set.capabilities()) {
            if ("CORE".equals(capability.tier())) {
                core.add(capability);
                capabilityCodes.add(capability.code());
            } else if ("IMPORTANT".equals(capability.tier())) {
                important.add(capability);
                capabilityCodes.add(capability.code());
            }
        }

        int coreCovered = 0;
        int importantCovered = 0;
        double confidenceSum = 0;
        int confidenceCount = 0;
        List<String> strengths = new ArrayList<>();
        List<CareerGapVO> gaps = new ArrayList<>();
        for (CareerCapabilityStat capability : core) {
            UserCapabilityVO evidence = userCapabilities.get(capability.code());
            if (evidence != null) {
                coreCovered++;
                confidenceSum += evidence.confidence().doubleValue();
                confidenceCount++;
                if (strengths.size() < 5) {
                    strengths.add(capability.name());
                }
            } else if (gaps.size() < MAX_GAPS) {
                gaps.add(gap(capability));
            }
        }
        for (CareerCapabilityStat capability : important) {
            UserCapabilityVO evidence = userCapabilities.get(capability.code());
            if (evidence != null) {
                importantCovered++;
                confidenceSum += evidence.confidence().doubleValue();
                confidenceCount++;
                if (strengths.size() < 5) {
                    strengths.add(capability.name());
                }
            } else if (gaps.size() < MAX_GAPS) {
                gaps.add(gap(capability));
            }
        }

        double coreRatio = core.isEmpty() ? 0 : (double) coreCovered / core.size();
        double importantRatio = important.isEmpty() ? 0 : (double) importantCovered / important.size();
        double coverage = core.isEmpty()
                ? importantRatio * careerRuleProperties.getCoverageImportantOnlyFactor()
                : coreRatio * careerRuleProperties.getCoverageCoreWeight()
                        + importantRatio * careerRuleProperties.getCoverageImportantWeight();
        double evidenceQuality = confidenceCount == 0
                ? careerRuleProperties.getDefaultEvidenceQuality()
                : confidenceSum / confidenceCount;
        double capabilityScore = coverage * (careerRuleProperties.getEvidenceBase()
                + careerRuleProperties.getEvidenceScale() * evidenceQuality);

        PreferenceResult preferenceResult = preferenceScore(family, direction, targetFamilies,
                targetCities, expectedSalary, userSeniority, directionJobs);
        double preferenceScore = preferenceResult.score();
        double behaviorScore = behavior.score();
        if ("INTERESTED".equals(feedback)) {
            preferenceScore = Math.min(1.0,
                    preferenceScore + careerRuleProperties.getInterestedDelta());
        } else if ("NOT_INTERESTED".equals(feedback)) {
            preferenceScore = Math.max(0.0,
                    preferenceScore - careerRuleProperties.getNotInterestedDelta());
        } else if ("APPLIED".equals(feedback)) {
            behaviorScore = Math.min(1.0,
                    behaviorScore + careerRuleProperties.getAppliedDelta());
        }

        double total = careerRuleProperties.getCapabilityWeight() * capabilityScore
                + careerRuleProperties.getPreferenceWeight() * preferenceScore
                + careerRuleProperties.getBehaviorWeight() * behaviorScore;
        int score = (int) Math.round(Math.max(0, Math.min(1, total)) * 100);

        List<String> reasons = new ArrayList<>();
        reasons.add("核心能力覆盖 " + coreCovered + "/" + core.size()
                + "，重要能力覆盖 " + importantCovered + "/" + important.size());
        reasons.add(preferenceResult.note());
        reasons.add(behavior.note());
        if (feedback != null) {
            reasons.add(feedbackNote(feedback));
        }
        if (!directionJobs.isEmpty()) {
            reasons.add("岗位库里有 " + directionJobs.size() + " 个该方向岗位");
        }
        if (set.source() != null && !"OBSERVED".equals(set.source())) {
            reasons.add("该方向公共数据还在积累，当前按基础能力参考");
        }

        double confidence = careerRuleProperties.getConfidenceBase()
                + careerRuleProperties.getConfidencePerItem()
                        * Math.min(profile.itemCount(), careerRuleProperties.getConfidenceMaxItems())
                + careerRuleProperties.getConfidencePerApplication()
                        * Math.min(behavior.applications,
                                careerRuleProperties.getConfidenceMaxApplications())
                + ("OBSERVED".equals(set.source())
                        ? careerRuleProperties.getConfidenceObservedBonus() : 0);
        confidence = Math.min(careerRuleProperties.getConfidenceCap(), confidence);
        BigDecimal confidenceValue = BigDecimal.valueOf(confidence).setScale(2, RoundingMode.HALF_UP);

        return new ScoredDirection(direction, family, score, BigDecimal.valueOf(coverage)
                .setScale(4, RoundingMode.HALF_UP), confidenceValue,
                set.source() == null ? "BASELINE" : set.source(),
                !"OBSERVED".equals(set.source()),
                coreCovered, core.size(), importantCovered, important.size(),
                directionJobs.size(), behavior.applications, preferenceScore, behaviorScore,
                feedback, capabilityCodes, reasons, strengths, gaps);
    }

    private CareerGapVO gap(CareerCapabilityStat capability) {
        String hint = "CORE".equals(capability.tier())
                ? "优先在项目或实习里补一条使用「" + capability.name() + "」的证据"
                : "补充一条「" + capability.name() + "」相关的项目结果或协作记录";
        return new CareerGapVO(capability.code(), capability.name(), capability.tier(), hint);
    }

    private PreferenceResult preferenceScore(CareerDirectionRow family, CareerDirectionRow direction,
            List<String> targetFamilies, List<String> targetCities, String expectedSalary,
            String userSeniority, List<ClassifiedJob> jobs) {
        double familyScore;
        if (targetFamilies.isEmpty()) {
            familyScore = 0.5;
        } else {
            familyScore = 0.15;
            Set<String> legacyCodes = legacyCodes(direction.code, family.code);
            for (String target : targetFamilies) {
                String resolved = jobFamilySupport.resolve(target);
                if (resolved != null && legacyCodes.contains(resolved)) {
                    familyScore = 1.0;
                    break;
                }
                String text = target.toLowerCase(Locale.ROOT);
                String familyName = family.name.toLowerCase(Locale.ROOT);
                String directionName = direction.name.toLowerCase(Locale.ROOT);
                if (text.contains(familyName) || familyName.contains(text)
                        || text.contains(directionName) || directionName.contains(text)) {
                    familyScore = 1.0;
                    break;
                }
            }
        }

        double cityScore = cityScore(targetCities, jobs);
        double salaryScore = salaryScore(expectedSalary, jobs);
        double seniorityScore = seniorityScore(userSeniority, jobs);
        double score = familyScore * careerRuleProperties.getPreferenceFamilyWeight()
                + cityScore * careerRuleProperties.getPreferenceCityWeight()
                + salaryScore * careerRuleProperties.getPreferenceSalaryWeight()
                + seniorityScore * careerRuleProperties.getPreferenceSeniorityWeight();

        List<String> notes = new ArrayList<>();
        if (targetFamilies.isEmpty()) {
            notes.add("目标岗位族未填写，按中性处理");
        } else if (familyScore >= 0.8) {
            notes.add("命中目标岗位族「" + String.join("、", targetFamilies) + "」");
        } else {
            notes.add("不在目标岗位族「" + String.join("、", targetFamilies) + "」内");
        }
        if (!targetCities.isEmpty() && !jobs.isEmpty()) {
            notes.add(cityScore >= 0.8 ? "目标城市命中该方向岗位" : "目标城市与该方向岗位不一致");
        }
        if (expectedSalary != null && !expectedSalary.isBlank() && !jobs.isEmpty()) {
            if (salaryScore >= 0.8) {
                notes.add("期望薪资与岗位薪资有重叠");
            } else if (salaryScore >= 0.5) {
                notes.add("期望薪资与岗位薪资接近");
            } else {
                notes.add("期望薪资与岗位薪资差距较大");
            }
        }
        if (userSeniority != null && !userSeniority.isBlank() && !jobs.isEmpty()) {
            if (seniorityScore >= 0.8) {
                notes.add("职级与该方向岗位基本一致");
            } else if (seniorityScore < 0.5) {
                notes.add("职级与该方向岗位存在差距");
            }
        }
        return new PreferenceResult(score, String.join("；", notes));
    }

    private double cityScore(List<String> targetCities, List<ClassifiedJob> jobs) {
        if (targetCities == null || targetCities.isEmpty() || jobs.isEmpty()) {
            return 0.5;
        }
        for (ClassifiedJob item : jobs) {
            String city = CitySupport.cityOf(item.job().city);
            if (city.isBlank()) {
                continue;
            }
            for (String target : targetCities) {
                String targetCity = CitySupport.cityOf(target);
                if (!targetCity.isEmpty()
                        && (city.contains(targetCity) || targetCity.contains(city))) {
                    return 1.0;
                }
            }
        }
        return 0.25;
    }

    private double salaryScore(String expectedSalary, List<ClassifiedJob> jobs) {
        SalaryParser.Range expected = SalaryParser.parse(expectedSalary);
        if (expected == null || jobs.isEmpty()) {
            return 0.5;
        }
        boolean found = false;
        double best = 0.25;
        for (ClassifiedJob item : jobs) {
            SalaryParser.Range actual = SalaryParser.parse(item.job().salaryRange);
            if (actual == null) {
                continue;
            }
            found = true;
            if (actual.min() <= expected.max() && expected.min() <= actual.max()) {
                return 1.0;
            }
            double gap = actual.min() > expected.max()
                    ? actual.min() - expected.max()
                    : expected.min() - actual.max();
            double base = Math.max(1, Math.min(actual.max(), expected.max()));
            if (gap / base <= careerRuleProperties.getSalaryNearRatio()) {
                best = Math.max(best, 0.6);
            }
        }
        return found ? best : 0.5;
    }

    private double seniorityScore(String userSeniority, List<ClassifiedJob> jobs) {
        int userLevel = seniorityLevel(userSeniority);
        if (userLevel == 0 || jobs.isEmpty()) {
            return 0.5;
        }
        boolean known = false;
        int best = 3;
        for (ClassifiedJob item : jobs) {
            int jobLevel = seniorityLevel(item.classification().seniority());
            if (jobLevel > 0) {
                known = true;
                best = Math.min(best, Math.abs(jobLevel - userLevel));
            }
        }
        if (!known) {
            return 0.5;
        }
        if (best == 0) {
            return 1.0;
        }
        return best <= 1 ? 0.6 : 0.3;
    }

    private static int seniorityLevel(String value) {
        if (value == null || value.isBlank()) {
            return 0;
        }
        return switch (value.trim().toUpperCase(Locale.ROOT)) {
            case "JUNIOR", "INTERN" -> 1;
            case "MID", "MIDDLE" -> 2;
            case "SENIOR", "LEAD", "EXPERT" -> 3;
            default -> 0;
        };
    }


    private static Set<String> legacyCodes(String directionCode, String familyCode) {
        return switch (directionCode) {
            case "BACKEND", "FULLSTACK", "FRONTEND", "TEST_DEV" -> Set.of("TECH");
            case "AI_APP" -> Set.of("TECH", "DATA");
            case "DATA_ENGINEER", "DATA_ANALYST" -> Set.of("DATA", "TECH");
            case "PRODUCT", "DESIGN" -> Set.of("PRODUCT", "DESIGN");
            case "OPERATION" -> Set.of("OPERATION");
            case "MARKETING", "SALES" -> Set.of("SALES");
            case "GENERAL" -> Set.of("OTHER");
            case "HR", "LEGAL_ADMIN", "PROCUREMENT", "QUALITY_MFG", "TEACHING",
                    "HEALTHCARE", "FINANCE_ANALYSIS", "RISK" -> Set.of();
            default -> switch (familyCode) {
                case "MARKETING_SALES" -> Set.of("SALES");
                case "PRODUCT_DESIGN" -> Set.of("PRODUCT", "DESIGN");
                default -> Set.of();
            };
        };
    }

    private Map<String, DirectionBehavior> behavior(long userId) {
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        List<ApplicationEntity> applications = applicationMapper.list(userId, null, null, null,
                null, null, now, null, null, MAX_APPLICATIONS);
        Map<String, DirectionBehavior> result = new HashMap<>();
        for (ApplicationEntity application : applications) {
            CareerMarketService.JobClassification classification =
                    careerMarketService.classifyJob(application.title, application.jobFamily);
            String direction = classification.directionCode();
            if (direction == null) {
                continue;
            }
            DirectionBehavior current = result.computeIfAbsent(direction, key -> new DirectionBehavior());
            current.applications++;
            if (PROGRESSED_STATUSES.contains(application.currentStatus)) {
                current.progressed++;
            }
        }
        return result;
    }

    private Map<String, List<ClassifiedJob>> userJobsByDirection(long userId) {
        List<JobEntity> jobs = jobMapper.listForCareerPicker(userId, null, MAX_APPLICATIONS);
        Map<String, List<ClassifiedJob>> result = new HashMap<>();
        for (JobEntity job : jobs) {
            CareerMarketService.JobClassification classification =
                    careerMarketService.classifyJob(job.title, job.jobFamily);
            if (classification.directionCode() != null) {
                result.computeIfAbsent(classification.directionCode(), key -> new ArrayList<>())
                        .add(new ClassifiedJob(job, classification));
            }
        }
        return result;
    }

    private List<CareerNeighborVO> neighbors(ScoredDirection item, List<ScoredDirection> all,
            Map<String, Set<String>> capabilityCodes) {
        Set<String> mine = capabilityCodes.getOrDefault(item.direction().code, Set.of());
        List<CareerNeighborVO> result = new ArrayList<>();
        for (ScoredDirection other : all) {
            if (other.direction().code.equals(item.direction().code)) {
                continue;
            }
            Set<String> theirs = capabilityCodes.getOrDefault(other.direction().code, Set.of());
            if (mine.isEmpty() || theirs.isEmpty()) {
                continue;
            }
            int shared = 0;
            for (String code : mine) {
                if (theirs.contains(code)) {
                    shared++;
                }
            }
            if (shared == 0) {
                continue;
            }
            double overlap = shared / (double) Math.min(mine.size(), theirs.size());
            if (overlap < 0.3) {
                continue;
            }
            result.add(new CareerNeighborVO(other.direction().code, other.direction().name,
                    (int) Math.round(overlap * 100), shared, Math.max(0, theirs.size() - shared)));
        }
        result.sort(Comparator.comparingInt(CareerNeighborVO::overlapPercent).reversed()
                .thenComparing(CareerNeighborVO::directionName));
        return List.copyOf(result.subList(0, Math.min(MAX_NEIGHBORS, result.size())));
    }

    private List<CareerWeeklyActionVO> weeklyActions(List<ScoredDirection> scored,
            List<CareerDirectionMatchVO> items) {
        if (scored.isEmpty()) {
            return List.of();
        }
        ScoredDirection top = scored.get(0);
        CareerDirectionMatchVO topItem = items.get(0);
        List<CareerWeeklyActionVO> actions = new ArrayList<>();
        if (!top.gaps().isEmpty()) {
            CareerGapVO gap = top.gaps().get(0);
            actions.add(new CareerWeeklyActionVO(
                    "补一条「" + gap.name() + "」证据，提升「" + top.direction().name + "」匹配度",
                    "EVIDENCE", top.direction().code));
        } else if (!"MAIN".equals(topItem.category())) {
            actions.add(new CareerWeeklyActionVO(
                    "先补齐简历里的项目或技能证据，再判断「" + top.direction().name + "」是否适合",
                    "EVIDENCE", top.direction().code));
        }
        if (top.userJobCount() > 0) {
            actions.add(new CareerWeeklyActionVO(
                    "从岗位库挑 1 个「" + top.direction().name + "」岗位，生成匹配报告",
                    "REPORT", top.direction().code));
        } else {
            actions.add(new CareerWeeklyActionVO(
                    "导入 1 个「" + top.direction().name + "」方向岗位，先验证机会",
                    "IMPORT", top.direction().code));
        }
        if (top.applications() == 0) {
            actions.add(new CareerWeeklyActionVO(
                    "投递 1 个「" + top.direction().name + "」方向岗位，验证方向判断",
                    "APPLY", top.direction().code));
        } else {
            actions.add(new CareerWeeklyActionVO(
                    "跟进「" + top.direction().name + "」方向已投递的 "
                            + top.applications() + " 个岗位",
                    "FOLLOW_UP", top.direction().code));
        }
        if (!topItem.neighbors().isEmpty()) {
            CareerNeighborVO neighbor = topItem.neighbors().get(0);
            actions.add(new CareerWeeklyActionVO(
                    "也看看接近方向「" + neighbor.directionName() + "」，能力重叠 "
                            + neighbor.overlapPercent() + "%",
                    "EXPLORE", neighbor.directionCode()));
        }
        return List.copyOf(actions.subList(0, Math.min(4, actions.size())));
    }

    private String category(ScoredDirection item, int index) {
        String category;
        if (index == 0 && item.score() >= 65 && item.coverage().doubleValue() >= 0.55) {
            category = "MAIN";
        } else if (item.score() >= 52) {
            category = "EXPLORE";
        } else if (item.score() >= 40 && item.behaviorScore() >= 0.55) {
            category = "SPRINT";
        } else {
            category = "NOT_RECOMMENDED";
        }
        if ("MAIN".equals(category) && "NOT_INTERESTED".equals(item.feedback())) {
            return "EXPLORE";
        }
        return category;
    }

    private static String categoryLabel(String category) {
        return switch (category) {
            case "MAIN" -> "主线";
            case "EXPLORE" -> "探索";
            case "SPRINT" -> "冲刺";
            default -> "不建议";
        };
    }

    private static String feedbackNote(String feedback) {
        return switch (feedback) {
            case "INTERESTED" -> "你标记过「感兴趣」，偏好分略有提升";
            case "NOT_INTERESTED" -> "你标记过「不感兴趣」，不会推荐为主线";
            case "APPLIED" -> "你标记过「已投递」，行为分略有提升";
            default -> "已记录方向反馈";
        };
    }

    private static String confidenceLabel(BigDecimal confidence) {
        double value = confidence == null ? 0 : confidence.doubleValue();
        if (value >= 0.7) {
            return "高";
        }
        if (value >= 0.45) {
            return "中";
        }
        return "低";
    }

    private List<String> readStringList(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            List<String> values = objectMapper.readValue(json, new TypeReference<List<String>>() { });
            return values == null ? List.of() : values;
        } catch (Exception ex) {
            log.warn("read profile list failed: {}", ex.getMessage());
            return List.of();
        }
    }

    private record PreferenceResult(double score, String note) {
    }


    private record ClassifiedJob(JobEntity job,
            CareerMarketService.JobClassification classification) {
    }

    private record ScoredDirection(CareerDirectionRow direction, CareerDirectionRow family,
            int score, BigDecimal coverage, BigDecimal confidence, String capabilityMode,
            boolean accumulating, int coreCovered, int coreTotal, int importantCovered,
            int importantTotal, int userJobCount, int applications, double preferenceScore,
            double behaviorScore, String feedback, Set<String> capabilityCodes,
            List<String> reasons, List<String> strengths, List<CareerGapVO> gaps) {
    }

    private static final class DirectionBehavior {

        static final DirectionBehavior EMPTY = new DirectionBehavior();

        int applications;
        int progressed;

        double score() {
            if (applications == 0) {
                return 0.5;
            }
            double rate = (double) progressed / applications;
            return Math.min(1.0, 0.35 + 0.12 * Math.min(applications, 5) + 0.3 * rate);
        }

        String note() {
            if (applications == 0) {
                return "还没有该方向的投递记录";
            }
            if (progressed == 0) {
                return "该方向已投递 " + applications + " 个岗位，暂时没有进入后续环节";
            }
            return "该方向已投递 " + applications + " 个岗位，其中 " + progressed + " 个进入查看/面试/Offer";
        }
    }
}

