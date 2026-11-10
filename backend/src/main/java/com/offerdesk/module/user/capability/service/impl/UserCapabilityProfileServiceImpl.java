package com.offerdesk.module.user.capability.service.impl;

import com.offerdesk.module.user.capability.service.UserCapabilityProfileService;

import com.offerdesk.common.web.RequestContext;
import com.offerdesk.module.user.capability.domain.entity.CapabilityEntity;
import com.offerdesk.module.user.resume.domain.entity.ResumeEntity;
import com.offerdesk.module.user.resume.domain.entity.ResumeItemEntity;
import com.offerdesk.module.user.capability.domain.entity.UserCapabilityEvidenceEntity;
import com.offerdesk.module.user.capability.domain.entity.UserCapabilityOverrideEntity;
import com.offerdesk.module.user.capability.mapper.CapabilityEvidenceMapper;
import com.offerdesk.module.user.career.mapper.CareerMarketMapper;
import com.offerdesk.module.user.resume.mapper.ResumeMapper;
import com.offerdesk.module.user.capability.domain.vo.UserCapabilityProfileVO;
import com.offerdesk.module.user.capability.domain.vo.UserCapabilityVO;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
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
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import com.offerdesk.common.api.BizException;
import com.offerdesk.common.api.ErrorCode;
import com.offerdesk.module.user.career.service.CareerMarketService;

/**
 * 从当前简历的能力条目生成用户能力画像，并把聚合结果缓存到 user_capability_evidence。
 *
 * <p>只有简历条目指纹变化时才重算，重复打开方向页不会重复累加证据。
 * 用户对低置信度能力的确认/排除保存在 user_capability_overrides，优先于自动抽取结果。
 */
@Service
public class UserCapabilityProfileServiceImpl implements UserCapabilityProfileService {

    private static final Object[] PROFILE_LOCKS = new Object[64];

    static {
        for (int i = 0; i < PROFILE_LOCKS.length; i++) {
            PROFILE_LOCKS[i] = new Object();
        }
    }

    private final ResumeMapper resumeMapper;
    private final CareerMarketMapper careerMarketMapper;
    private final CareerMarketService careerMarketService;
    private final CapabilityEvidenceMapper evidenceMapper;
    private final TransactionTemplate transactionTemplate;

    public UserCapabilityProfileServiceImpl(ResumeMapper resumeMapper,
            CareerMarketMapper careerMarketMapper,
            CareerMarketService careerMarketService,
            CapabilityEvidenceMapper evidenceMapper,
            PlatformTransactionManager transactionManager) {
        this.resumeMapper = resumeMapper;
        this.careerMarketMapper = careerMarketMapper;
        this.careerMarketService = careerMarketService;
        this.evidenceMapper = evidenceMapper;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    public UserCapabilityProfileVO profile() {
        return profile(RequestContext.requireUserId());
    }

    public UserCapabilityProfileVO profile(long userId) {
        synchronized (PROFILE_LOCKS[(int) (userId & (PROFILE_LOCKS.length - 1))]) {
            return profileLocked(userId);
        }
    }

    private UserCapabilityProfileVO profileLocked(long userId) {
        ResumeEntity resume = resumeMapper.findCurrentResume(userId);
        List<UserCapabilityOverrideEntity> overrides = evidenceMapper.listOverrides(userId);
        if (resume == null) {
            clearSnapshot(userId);
            return applyOverrides(null, 0, List.of(), overrides);
        }

        List<ResumeItemEntity> items = resumeMapper.listItems(userId, resume.id);
        String fingerprint = fingerprint(resume, items, careerMarketMapper.aliasVersion());
        List<UserCapabilityVO> capabilities;
        if (fingerprint.equals(evidenceMapper.findFingerprint(userId))) {
            capabilities = evidenceMapper.listEvidence(userId).stream()
                    .map(this::toVO).toList();
        } else {
            Computed computed = compute(resume, items, fingerprint);
            persist(userId, resume, computed);
            capabilities = computed.capabilities();
        }
        return applyOverrides(resume.name, items.size(), capabilities, overrides);
    }

    /** 用户确认/排除能力后重新返回画像。 */
    public UserCapabilityProfileVO override(String capabilityCode, String action, String note) {
        long userId = RequestContext.requireUserId();
        CapabilityEntity capability = careerMarketMapper.findCapability(capabilityCode);
        if (capability == null) {
            throw new com.offerdesk.common.api.BizException(
                    com.offerdesk.common.api.ErrorCode.NOT_FOUND);
        }
        String normalized = action == null ? "" : action.trim().toUpperCase(Locale.ROOT);
        if ("CLEAR".equals(normalized)) {
            evidenceMapper.deleteOverride(userId, capability.id);
        } else if ("CONFIRM".equals(normalized) || "EXCLUDE".equals(normalized)) {
            UserCapabilityOverrideEntity entity = new UserCapabilityOverrideEntity();
            entity.userId = userId;
            entity.capabilityId = capability.id;
            entity.action = normalized;
            entity.note = note == null || note.isBlank() ? null : note.trim();
            evidenceMapper.upsertOverride(entity);
        } else {
            throw new com.offerdesk.common.api.BizException(
                    com.offerdesk.common.api.ErrorCode.INVALID_PARAM, "修正类型不合法");
        }
        return profile(userId);
    }

    private Computed compute(ResumeEntity resume, List<ResumeItemEntity> items, String fingerprint) {
        if (items.isEmpty()) {
            return new Computed(fingerprint, List.of(), List.of());
        }
        List<String> texts = new ArrayList<>(items.size());
        for (ResumeItemEntity item : items) {
            texts.add(itemText(item));
        }
        List<Map<Long, Integer>> matches = careerMarketService.matchCapabilitiesPerText(texts);

        Map<Long, Evidence> evidence = new LinkedHashMap<>();
        for (int i = 0; i < items.size(); i++) {
            ResumeItemEntity item = items.get(i);
            for (Long capabilityId : matches.get(i).keySet()) {
                Evidence current = evidence.computeIfAbsent(capabilityId, key -> new Evidence());
                current.count++;
                current.sources.add(sourceOf(item.category));
                if (item.metrics != null && !item.metrics.isBlank()) {
                    current.metricEvidence = true;
                }
                if (item.updatedAt != null && (current.lastUsed == null
                        || item.updatedAt.isAfter(current.lastUsed))) {
                    current.lastUsed = item.updatedAt;
                }
            }
        }

        Map<Long, CapabilityEntity> catalog = new HashMap<>();
        for (CapabilityEntity capability : careerMarketMapper.listCapabilityCatalog()) {
            catalog.put(capability.id, capability);
        }

        List<UserCapabilityVO> capabilities = new ArrayList<>();
        List<UserCapabilityEvidenceEntity> rows = new ArrayList<>();
        for (Map.Entry<Long, Evidence> entry : evidence.entrySet()) {
            CapabilityEntity capability = catalog.get(entry.getKey());
            if (capability == null) {
                continue;
            }
            Evidence value = entry.getValue();
            String level = evidenceLevel(value);
            BigDecimal confidence = confidence(value);
            String sources = String.join(",", value.sources);
            capabilities.add(new UserCapabilityVO(capability.code, capability.name, level,
                    confidence, value.count, List.copyOf(value.sources), false));
            UserCapabilityEvidenceEntity row = new UserCapabilityEvidenceEntity();
            row.userId = resume.userId;
            row.capabilityId = capability.id;
            row.evidenceLevel = level;
            row.confidence = confidence;
            row.evidenceCount = value.count;
            row.sources = sources;
            row.lastUsedAt = value.lastUsed;
            row.sourceFingerprint = fingerprint;
            rows.add(row);
        }
        capabilities.sort(Comparator.comparing(UserCapabilityVO::confidence).reversed()
                .thenComparing(UserCapabilityVO::name));
        return new Computed(fingerprint, List.copyOf(capabilities), List.copyOf(rows));
    }

    private void persist(long userId, ResumeEntity resume, Computed computed) {
        transactionTemplate.executeWithoutResult(status -> {
            evidenceMapper.deleteEvidence(userId);
            for (UserCapabilityEvidenceEntity row : computed.evidence()) {
                evidenceMapper.insertEvidence(row);
            }
            evidenceMapper.upsertSnapshot(userId, resume.id, computed.fingerprint());
        });
    }

    private void clearSnapshot(long userId) {
        transactionTemplate.executeWithoutResult(status -> {
            evidenceMapper.deleteEvidence(userId);
            evidenceMapper.upsertSnapshot(userId, null, sha256("no-resume"));
        });
    }

    private UserCapabilityProfileVO applyOverrides(String resumeName, int itemCount,
            List<UserCapabilityVO> capabilities, List<UserCapabilityOverrideEntity> overrides) {
        Map<String, UserCapabilityVO> active = new LinkedHashMap<>();
        for (UserCapabilityVO capability : capabilities) {
            active.put(capability.code(), capability);
        }
        List<UserCapabilityVO> excluded = new ArrayList<>();
        for (UserCapabilityOverrideEntity override : overrides) {
            if ("EXCLUDE".equals(override.action)) {
                active.remove(override.code);
                excluded.add(new UserCapabilityVO(override.code, override.name, "EXCLUDED",
                        BigDecimal.ZERO, 0, List.of("用户排除"), false));
            } else if ("CONFIRM".equals(override.action)) {
                UserCapabilityVO current = active.get(override.code);
                List<String> sources = new ArrayList<>();
                sources.add("用户确认");
                if (current != null) {
                    sources.addAll(current.sources());
                }
                active.put(override.code, new UserCapabilityVO(override.code, override.name,
                        "CONFIRMED", BigDecimal.valueOf(0.95),
                        current == null ? 0 : current.evidenceCount(),
                        List.copyOf(sources), true));
            }
        }
        excluded.sort(Comparator.comparing(UserCapabilityVO::name));
        return new UserCapabilityProfileVO(resumeName, itemCount, active.size(),
                List.copyOf(active.values()), List.copyOf(excluded));
    }

    private UserCapabilityVO toVO(UserCapabilityEvidenceEntity row) {
        List<String> sources = row.sources == null || row.sources.isBlank()
                ? List.of() : List.of(row.sources.split(","));
        boolean confirmed = "CONFIRMED".equals(row.evidenceLevel)
                || sources.contains("用户确认");
        return new UserCapabilityVO(row.code, row.name, row.evidenceLevel, row.confidence,
                row.evidenceCount == null ? 0 : row.evidenceCount, sources, confirmed);
    }

    private static String fingerprint(ResumeEntity resume, List<ResumeItemEntity> items,
            String aliasVersion) {
        long maxId = 0;
        long sumVersion = 0;
        String maxUpdated = "";
        for (ResumeItemEntity item : items) {
            maxId = Math.max(maxId, item.id == null ? 0 : item.id);
            sumVersion += item.version == null ? 0 : item.version;
            if (item.updatedAt != null) {
                String value = item.updatedAt.toString();
                if (value.compareTo(maxUpdated) > 0) {
                    maxUpdated = value;
                }
            }
        }
        return sha256(resume.id + "|" + items.size() + "|" + maxId + "|" + sumVersion + "|"
                + maxUpdated + "|" + (aliasVersion == null ? "" : aliasVersion));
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

    private static String sha256(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder builder = new StringBuilder(digest.length * 2);
            for (byte item : digest) {
                builder.append(String.format("%02x", item));
            }
            return builder.toString();
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }

    private static final class Evidence {

        private int count;
        private boolean metricEvidence;
        private LocalDateTime lastUsed;
        private final Set<String> sources = new HashSet<>();
    }

    private record Computed(String fingerprint, List<UserCapabilityVO> capabilities,
            List<UserCapabilityEvidenceEntity> evidence) {
    }
}
