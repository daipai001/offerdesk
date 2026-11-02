package com.offerdesk.user.service;

import com.offerdesk.common.web.RequestContext;
import com.offerdesk.user.entity.CapabilityEntity;
import com.offerdesk.user.entity.ResumeEntity;
import com.offerdesk.user.entity.ResumeItemEntity;
import com.offerdesk.user.mapper.CareerMarketMapper;
import com.offerdesk.user.mapper.ResumeMapper;
import com.offerdesk.user.vo.UserCapabilityProfileVO;
import com.offerdesk.user.vo.UserCapabilityVO;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;

/**
 * 从当前简历的能力条目实时生成用户能力画像。
 *
 * <p>同一份简历重复计算不会累加：证据按“条目 + 能力”去重，再按能力汇总。
 * 只有技能标签没有项目/实习等正文证据时，仍标记为可用，但置信度较低。
 */
@Service
public class UserCapabilityProfileService {

    private final ResumeMapper resumeMapper;
    private final CareerMarketMapper careerMarketMapper;
    private final CareerMarketService careerMarketService;

    public UserCapabilityProfileService(ResumeMapper resumeMapper,
            CareerMarketMapper careerMarketMapper,
            CareerMarketService careerMarketService) {
        this.resumeMapper = resumeMapper;
        this.careerMarketMapper = careerMarketMapper;
        this.careerMarketService = careerMarketService;
    }

    public UserCapabilityProfileVO profile() {
        return profile(RequestContext.requireUserId());
    }

    public UserCapabilityProfileVO profile(long userId) {
        ResumeEntity resume = resumeMapper.findCurrentResume(userId);
        if (resume == null) {
            return new UserCapabilityProfileVO(null, 0, 0, List.of());
        }
        List<ResumeItemEntity> items = resumeMapper.listItems(userId, resume.id);
        if (items.isEmpty()) {
            return new UserCapabilityProfileVO(resume.name, 0, 0, List.of());
        }

        List<String> texts = new ArrayList<>(items.size());
        for (ResumeItemEntity item : items) {
            texts.add(itemText(item));
        }
        List<Map<Long, Integer>> matches = careerMarketService.matchCapabilitiesPerText(texts);

        Map<Long, Evidence> evidence = new LinkedHashMap<>();
        for (int i = 0; i < items.size(); i++) {
            ResumeItemEntity item = items.get(i);
            Map<Long, Integer> byCapability = matches.get(i);
            for (Long capabilityId : byCapability.keySet()) {
                Evidence current = evidence.computeIfAbsent(capabilityId, key -> new Evidence());
                current.count++;
                current.sources.add(sourceOf(item.category));
                if (item.metrics != null && !item.metrics.isBlank()) {
                    current.metricEvidence = true;
                }
            }
        }

        Map<Long, CapabilityEntity> catalog = new HashMap<>();
        for (CapabilityEntity capability : careerMarketMapper.listCapabilityCatalog()) {
            catalog.put(capability.id, capability);
        }

        List<UserCapabilityVO> capabilities = new ArrayList<>();
        for (Map.Entry<Long, Evidence> entry : evidence.entrySet()) {
            CapabilityEntity capability = catalog.get(entry.getKey());
            if (capability == null) {
                continue;
            }
            Evidence value = entry.getValue();
            BigDecimal confidence = confidence(value);
            capabilities.add(new UserCapabilityVO(capability.code, capability.name,
                    evidenceLevel(value), confidence, value.count, List.copyOf(value.sources)));
        }
        capabilities.sort(Comparator.comparing(UserCapabilityVO::confidence).reversed()
                .thenComparing(UserCapabilityVO::name));
        return new UserCapabilityProfileVO(resume.name, items.size(), capabilities.size(),
                List.copyOf(capabilities));
    }

    private static String itemText(ResumeItemEntity item) {
        StringBuilder builder = new StringBuilder();
        append(builder, item.title);
        append(builder, item.content);
        append(builder, item.metrics);
        append(builder, item.skillTags);
        append(builder, item.rawTags);
        return builder.toString();
    }

    private static void append(StringBuilder builder, String value) {
        if (value != null && !value.isBlank()) {
            builder.append(' ').append(value);
        }
    }

    private static BigDecimal confidence(Evidence evidence) {
        double score = 0.45 + 0.12 * evidence.count;
        if (evidence.metricEvidence) {
            score += 0.18;
        }
        if (evidence.sources.contains("项目") || evidence.sources.contains("实习")
                || evidence.sources.contains("工作经历")) {
            score += 0.05;
        }
        score = Math.min(0.95, score);
        return BigDecimal.valueOf(score).setScale(2, RoundingMode.HALF_UP);
    }

    private static String evidenceLevel(Evidence evidence) {
        if (evidence.metricEvidence || evidence.count >= 2) {
            return "STRONG";
        }
        return "MEDIUM";
    }

    private static String sourceOf(String category) {
        if (category == null) {
            return "简历";
        }
        return switch (category.toUpperCase(Locale.ROOT)) {
            case "PROJECT" -> "项目";
            case "INTERNSHIP" -> "实习";
            case "WORK", "WORK_EXPERIENCE" -> "工作经历";
            case "SKILL" -> "技能清单";
            case "AWARD" -> "获奖";
            case "EDUCATION" -> "教育";
            default -> "简历";
        };
    }

    private static final class Evidence {

        private int count;
        private boolean metricEvidence;
        private final Set<String> sources = new HashSet<>();
    }
}
