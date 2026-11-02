package com.offerdesk.user.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.offerdesk.common.web.RequestContext;
import com.offerdesk.user.entity.ApplicationEntity;
import com.offerdesk.user.entity.CareerDirectionRow;
import com.offerdesk.user.entity.JobEntity;
import com.offerdesk.user.entity.UserProfileEntity;
import com.offerdesk.user.mapper.ApplicationMapper;
import com.offerdesk.user.mapper.CareerMarketMapper;
import com.offerdesk.user.mapper.JobMapper;
import com.offerdesk.user.mapper.UserProfileMapper;
import com.offerdesk.user.vo.CareerCapabilitySet;
import com.offerdesk.user.vo.CareerCapabilityStat;
import com.offerdesk.user.vo.CareerDirectionMatchVO;
import com.offerdesk.user.vo.CareerGapVO;
import com.offerdesk.user.vo.CareerRecommendationVO;
import com.offerdesk.user.vo.UserCapabilityProfileVO;
import com.offerdesk.user.vo.UserCapabilityVO;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * 方向匹配引擎：规则计算，AI 不参与最终分数。
 *
 * <p>分数由三部分组成：能力覆盖 65%、偏好匹配 20%、行为反馈 15%。
 * 能力覆盖只统计核心/重要能力；公共统计不足时使用职业大类基线，
 * 此时会标记 accumulating=true，不把基线伪装成真实大众统计。
 */
@Service
public class CareerDirectionMatchService {

    private static final Logger log = LoggerFactory.getLogger(CareerDirectionMatchService.class);
    private static final int MAX_APPLICATIONS = 500;
    private static final int MAX_GAPS = 6;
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
    private final ObjectMapper objectMapper;

    public CareerDirectionMatchService(CareerMarketMapper careerMarketMapper,
            CareerMarketQueryService careerMarketQueryService,
            CareerMarketService careerMarketService,
            UserCapabilityProfileService userCapabilityProfileService,
            UserProfileMapper userProfileMapper,
            ApplicationMapper applicationMapper,
            JobMapper jobMapper,
            JobFamilySupport jobFamilySupport,
            ObjectMapper objectMapper) {
        this.careerMarketMapper = careerMarketMapper;
        this.careerMarketQueryService = careerMarketQueryService;
        this.careerMarketService = careerMarketService;
        this.userCapabilityProfileService = userCapabilityProfileService;
        this.userProfileMapper = userProfileMapper;
        this.applicationMapper = applicationMapper;
        this.jobMapper = jobMapper;
        this.jobFamilySupport = jobFamilySupport;
        this.objectMapper = objectMapper;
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

        Map<String, DirectionBehavior> behavior = behavior(userId);
        Map<String, Integer> userJobCounts = userJobCounts(userId);

        List<CareerDirectionRow> directions = careerMarketMapper.listDirections();
        Map<String, CareerDirectionRow> byCode = new LinkedHashMap<>();
        for (CareerDirectionRow row : directions) {
            byCode.put(row.code, row);
        }

        List<ScoredDirection> scored = new ArrayList<>();
        for (CareerDirectionRow direction : directions) {
            if (direction.parentCode == null || direction.parentCode.isBlank()) {
                continue;
            }
            CareerDirectionRow family = byCode.get(direction.parentCode);
            if (family == null) {
                continue;
            }
            CareerCapabilitySet set = careerMarketQueryService.resolve(null, family.code, direction.code);
            scored.add(score(profile, preference, targetFamilies, family, direction, set,
                    behavior.getOrDefault(direction.code, DirectionBehavior.EMPTY),
                    userJobCounts.getOrDefault(direction.code, 0)));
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
                    item.reasons(),
                    item.strengths(),
                    item.gaps()));
        }
        boolean evidenceReady = profile.itemCount() > 0 && !profile.capabilities().isEmpty();
        return new CareerRecommendationVO(profile.resumeName(), profile.itemCount(),
                profile.evidenceCount(), evidenceReady, List.copyOf(items));
    }

    private ScoredDirection score(UserCapabilityProfileVO profile, UserProfileEntity preference,
            List<String> targetFamilies, CareerDirectionRow family, CareerDirectionRow direction,
            CareerCapabilitySet set, DirectionBehavior behavior, int userJobCount) {
        Map<String, UserCapabilityVO> userCapabilities = new HashMap<>();
        for (UserCapabilityVO capability : profile.capabilities()) {
            userCapabilities.put(capability.code(), capability);
        }

        List<CareerCapabilityStat> core = new ArrayList<>();
        List<CareerCapabilityStat> important = new ArrayList<>();
        for (CareerCapabilityStat capability : set.capabilities()) {
            if ("CORE".equals(capability.tier())) {
                core.add(capability);
            } else if ("IMPORTANT".equals(capability.tier())) {
                important.add(capability);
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
                ? importantRatio * 0.6
                : coreRatio * 0.7 + importantRatio * 0.3;
        double evidenceQuality = confidenceCount == 0 ? 0.25 : confidenceSum / confidenceCount;
        double capabilityScore = coverage * (0.75 + 0.25 * evidenceQuality);

        double preferenceScore = preferenceScore(family, direction, targetFamilies);
        double behaviorScore = behavior.score();
        double total = 0.65 * capabilityScore + 0.20 * preferenceScore + 0.15 * behaviorScore;
        int score = (int) Math.round(Math.max(0, Math.min(1, total)) * 100);

        List<String> reasons = new ArrayList<>();
        reasons.add("核心能力覆盖 " + coreCovered + "/" + core.size()
                + "，重要能力覆盖 " + importantCovered + "/" + important.size());
        if (targetFamilies.isEmpty()) {
            reasons.add("还没有填写目标岗位族，偏好按中性处理");
        } else if (preferenceScore >= 0.8) {
            reasons.add("命中目标岗位族「" + String.join("、", targetFamilies) + "」");
        } else {
            reasons.add("不在目标岗位族「" + String.join("、", targetFamilies) + "」内");
        }
        reasons.add(behavior.note());
        if (userJobCount > 0) {
            reasons.add("岗位库里有 " + userJobCount + " 个该方向岗位");
        }
        if (set.source() != null && !"OBSERVED".equals(set.source())) {
            reasons.add("该方向公共数据还在积累，当前按基础能力参考");
        }

        double confidence = 0.2 + 0.05 * Math.min(profile.itemCount(), 8)
                + 0.04 * Math.min(behavior.applications, 5)
                + ("OBSERVED".equals(set.source()) ? 0.05 : 0);
        confidence = Math.min(0.9, confidence);
        BigDecimal confidenceValue = BigDecimal.valueOf(confidence).setScale(2, RoundingMode.HALF_UP);

        return new ScoredDirection(direction, family, score, BigDecimal.valueOf(coverage)
                .setScale(4, RoundingMode.HALF_UP), confidenceValue,
                set.source() == null ? "BASELINE" : set.source(),
                !"OBSERVED".equals(set.source()),
                coreCovered, core.size(), importantCovered, important.size(),
                userJobCount, behaviorScore, reasons, strengths, gaps);
    }

    private CareerGapVO gap(CareerCapabilityStat capability) {
        String hint = "CORE".equals(capability.tier())
                ? "优先在项目或实习里补一条使用「" + capability.name() + "」的证据"
                : "补充一条「" + capability.name() + "」相关的项目结果或协作记录";
        return new CareerGapVO(capability.code(), capability.name(), capability.tier(), hint);
    }

    private double preferenceScore(CareerDirectionRow family, CareerDirectionRow direction,
            List<String> targets) {
        if (targets == null || targets.isEmpty()) {
            return 0.5;
        }
        Set<String> legacyCodes = legacyCodes(direction.code, family.code);
        for (String target : targets) {
            String resolved = jobFamilySupport.resolve(target);
            if (resolved != null && legacyCodes.contains(resolved)) {
                return 1.0;
            }
            String text = target.toLowerCase(Locale.ROOT);
            if (text.contains(family.name.toLowerCase(Locale.ROOT))
                    || text.contains(direction.name.toLowerCase(Locale.ROOT))) {
                return 1.0;
            }
        }
        return 0.15;
    }

    private static Set<String> legacyCodes(String directionCode, String familyCode) {
        return switch (directionCode) {
            case "BACKEND", "FULLSTACK", "FRONTEND", "TEST_DEV" -> Set.of("TECH");
            case "AI_APP" -> Set.of("TECH", "DATA");
            case "DATA_ENGINEER", "DATA_ANALYST" -> Set.of("DATA", "TECH");
            case "PRODUCT" -> Set.of("PRODUCT", "DESIGN");
            case "OPERATION" -> Set.of("OPERATION");
            default -> switch (familyCode) {
                case "MARKETING_SALES" -> Set.of("SALES");
                case "PRODUCT_DESIGN" -> Set.of("PRODUCT", "DESIGN");
                default -> Set.of();
            };
        };
    }

    private Map<String, DirectionBehavior> behavior(long userId) {
        LocalDateTime now = LocalDateTime.now(java.time.ZoneOffset.UTC);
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

    private Map<String, Integer> userJobCounts(long userId) {
        List<JobEntity> jobs = jobMapper.listForCareerPicker(userId, null, MAX_APPLICATIONS);
        Map<String, Integer> result = new HashMap<>();
        for (JobEntity job : jobs) {
            CareerMarketService.JobClassification classification =
                    careerMarketService.classifyJob(job.title, job.jobFamily);
            if (classification.directionCode() != null) {
                result.merge(classification.directionCode(), 1, Integer::sum);
            }
        }
        return result;
    }

    private String category(ScoredDirection item, int index) {
        if (index == 0 && item.score() >= 65 && item.coverage().doubleValue() >= 0.55) {
            return "MAIN";
        }
        if (item.score() >= 52) {
            return "EXPLORE";
        }
        if (item.score() >= 40 && item.behaviorScore() >= 0.55) {
            return "SPRINT";
        }
        return "NOT_RECOMMENDED";
    }

    private static String categoryLabel(String category) {
        return switch (category) {
            case "MAIN" -> "主线";
            case "EXPLORE" -> "探索";
            case "SPRINT" -> "冲刺";
            default -> "不建议";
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

    private record ScoredDirection(CareerDirectionRow direction, CareerDirectionRow family,
            int score, BigDecimal coverage, BigDecimal confidence, String capabilityMode,
            boolean accumulating, int coreCovered, int coreTotal, int importantCovered,
            int importantTotal, int userJobCount, double behaviorScore, List<String> reasons,
            List<String> strengths, List<CareerGapVO> gaps) {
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
