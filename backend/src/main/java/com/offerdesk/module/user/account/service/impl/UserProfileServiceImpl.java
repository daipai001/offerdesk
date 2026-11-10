package com.offerdesk.module.user.account.service.impl;

import com.offerdesk.module.user.account.service.UserProfileService;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.offerdesk.common.api.BizException;
import com.offerdesk.common.api.ErrorCode;
import com.offerdesk.common.web.RequestContext;
import com.offerdesk.module.user.account.domain.dto.UserProfileUpdateRequest;
import com.offerdesk.module.user.account.domain.entity.UserProfileEntity;
import com.offerdesk.module.user.account.mapper.UserProfileMapper;
import com.offerdesk.module.user.job.support.JobFamilySupport;
import com.offerdesk.module.user.account.domain.vo.UserProfileVO;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 用户画像：结构化字段维护、技能标签聚合与统计。
 * 技能画像由能力库标签实时聚合，不单独落表，避免条目变化后画像过期。
 */
@Service
public class UserProfileServiceImpl implements UserProfileService {

    private static final ZoneId USER_ZONE = ZoneId.of("Asia/Shanghai");
    private static final int MAX_SKILLS = 50;

    private final UserProfileMapper profileMapper;
    private final JobFamilySupport familySupport;
    private final ObjectMapper objectMapper;

    public UserProfileServiceImpl(UserProfileMapper profileMapper, JobFamilySupport familySupport,
            ObjectMapper objectMapper) {
        this.profileMapper = profileMapper;
        this.familySupport = familySupport;
        this.objectMapper = objectMapper;
    }

    public UserProfileVO get() {
        long userId = RequestContext.requireUserId();
        UserProfileEntity profile = profileMapper.findByUser(userId);
        List<UserProfileVO.SkillItem> skills = aggregateSkills(userId);
        UserProfileVO.Stats stats = new UserProfileVO.Stats(
                profileMapper.countResumeItems(userId),
                skills.size(),
                profileMapper.countApplications(userId),
                profileMapper.countInterviews(userId));
        UserProfileVO.Behavior behavior = behavior(userId);

        if (profile == null) {
            return new UserProfileVO(Long.toString(userId), null, null, "未填写", List.of(), null,
                    List.of(), null, "未填写", skills, stats, behavior, null);
        }
        return new UserProfileVO(
                Long.toString(userId),
                profile.yearsExperience,
                profile.highestDegree,
                degreeText(profile.highestDegree),
                readList(profile.targetCities),
                profile.expectedSalary,
                readList(profile.targetFamilies),
                profile.seniority,
                seniorityText(profile.seniority),
                skills,
                stats,
                behavior,
                toOffset(profile.updatedAt));
    }

    @Transactional
    public UserProfileVO update(UserProfileUpdateRequest request) {
        long userId = RequestContext.requireUserId();
        UserProfileEntity profile = profileMapper.findByUser(userId);
        if (profile == null) {
            profile = new UserProfileEntity();
            profile.userId = userId;
        }

        if (Boolean.TRUE.equals(request.clearYearsExperience())) {
            profile.yearsExperience = null;
        } else if (request.yearsExperience() != null) {
            profile.yearsExperience = request.yearsExperience().setScale(1, RoundingMode.HALF_UP);
        }
        if (Boolean.TRUE.equals(request.clearHighestDegree())) {
            profile.highestDegree = null;
        } else if (request.highestDegree() != null) {
            profile.highestDegree = request.highestDegree();
        }
        if (request.targetCities() != null) {
            profile.targetCities = writeList(cleanList(request.targetCities(), 5));
        }
        if (request.expectedSalary() != null) {
            profile.expectedSalary = blankToNull(request.expectedSalary());
        }
        if (request.targetFamilies() != null) {
            profile.targetFamilies = writeList(cleanList(request.targetFamilies(), 8));
        }
        if (Boolean.TRUE.equals(request.clearSeniority())) {
            profile.seniority = null;
        } else if (request.seniority() != null) {
            profile.seniority = request.seniority();
        }
        profileMapper.upsert(profile);
        return get();
    }

    /** 行为画像：投递转化与投递最多的岗位族。 */
    private UserProfileVO.Behavior behavior(long userId) {
        Map<String, Integer> statuses = new HashMap<>();
        for (Map<String, Object> row : profileMapper.countByStatus(userId)) {
            statuses.put(String.valueOf(row.get("status")), (int) toLong(row.get("count")));
        }
        int applications = profileMapper.countApplications(userId);
        int interviewed = profileMapper.countInterviewedApplications(userId);
        int offers = statuses.getOrDefault("OFFER", 0)
                + statuses.getOrDefault("ACCEPTED", 0)
                + statuses.getOrDefault("DECLINED", 0);
        int rejections = statuses.getOrDefault("REJECTED", 0);
        int withdrawn = statuses.getOrDefault("WITHDRAWN", 0);
        LocalDateTime cutoff = LocalDateTime.now(ZoneOffset.UTC).minusDays(21);
        int matured = profileMapper.countMaturedApplications(userId, cutoff);
        int maturedInterviewed = profileMapper.countMaturedInterviewedApplications(userId, cutoff);
        int maturedOffers = profileMapper.countMaturedOffers(userId, cutoff);
        int interviewRate = percent(maturedInterviewed, matured);
        int offerRate = percent(maturedOffers, matured);
        int[] interviewCi = wilson(maturedInterviewed, matured);
        int[] offerCi = wilson(maturedOffers, matured);

        List<UserProfileVO.FamilyCount> topFamilies = new ArrayList<>();
        for (Map<String, Object> row : profileMapper.topAppliedFamilies(userId)) {
            String family = String.valueOf(row.get("family"));
            topFamilies.add(new UserProfileVO.FamilyCount(family, familySupport.textOf(family),
                    (int) toLong(row.get("count"))));
        }
        return new UserProfileVO.Behavior(applications, matured, interviewed, maturedInterviewed,
                offers, maturedOffers, rejections, withdrawn, interviewRate, interviewCi[0], interviewCi[1],
                offerRate, offerCi[0], offerCi[1], topFamilies);
    }

    private int percent(int numerator, int denominator) {
        return denominator == 0 ? 0 : Math.round(numerator * 100f / denominator);
    }

    /**
     * Wilson 95% 区间，返回 [low, high]；样本为 0 时返回 [0, 100]。
     */
    private int[] wilson(int numerator, int denominator) {
        if (denominator == 0) {
            return new int[] {0, 100};
        }
        double n = denominator;
        double p = numerator / n;
        double z = 1.96;
        double denominatorPart = 1 + z * z / n;
        double center = (p + z * z / (2 * n)) / denominatorPart;
        double margin = z * Math.sqrt(p * (1 - p) / n + z * z / (4 * n * n)) / denominatorPart;
        int low = (int) Math.round(Math.max(0, center - margin) * 100);
        int high = (int) Math.round(Math.min(1, center + margin) * 100);
        return new int[] {low, high};
    }

    /** 能力库标签按出现次数聚合，同名标签只算一次（不区分大小写）。 */
    private List<UserProfileVO.SkillItem> aggregateSkills(long userId) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        Map<String, String> display = new LinkedHashMap<>();
        for (String json : profileMapper.listSkillTags(userId)) {
            for (String tag : readList(json)) {
                String value = tag == null ? "" : tag.trim();
                if (value.isEmpty()) {
                    continue;
                }
                String key = value.toLowerCase(Locale.ROOT);
                counts.merge(key, 1, Integer::sum);
                display.putIfAbsent(key, value);
            }
        }
        List<UserProfileVO.SkillItem> skills = new ArrayList<>();
        counts.forEach((key, count) -> skills.add(new UserProfileVO.SkillItem(display.get(key), count)));
        return skills.stream()
                .sorted((a, b) -> a.count() == b.count()
                        ? a.name().compareToIgnoreCase(b.name()) : Integer.compare(b.count(), a.count()))
                .limit(MAX_SKILLS)
                .toList();
    }

    private List<String> cleanList(List<String> values, int max) {
        List<String> result = new ArrayList<>();
        for (String value : values) {
            if (value == null) {
                continue;
            }
            String trimmed = value.trim();
            if (trimmed.isEmpty() || result.contains(trimmed)) {
                continue;
            }
            result.add(trimmed.length() > 32 ? trimmed.substring(0, 32) : trimmed);
            if (result.size() >= max) {
                break;
            }
        }
        return result;
    }

    private List<String> readList(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<List<String>>() {
            });
        } catch (JsonProcessingException ex) {
            return List.of();
        }
    }

    private String writeList(List<String> values) {
        try {
            return objectMapper.writeValueAsString(values);
        } catch (JsonProcessingException ex) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "画像数据序列化失败");
        }
    }

    private String degreeText(String degree) {
        if (degree == null) {
            return "未填写";
        }
        return switch (degree) {
            case "ASSOCIATE" -> "大专";
            case "BACHELOR" -> "本科";
            case "MASTER" -> "硕士";
            case "DOCTOR" -> "博士";
            default -> "未填写";
        };
    }

    private String seniorityText(String seniority) {
        if (seniority == null) {
            return "未填写";
        }
        return switch (seniority) {
            case "JUNIOR" -> "初级";
            case "MID" -> "中级";
            case "SENIOR" -> "高级";
            case "LEAD" -> "负责人";
            default -> "未填写";
        };
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private long toLong(Object value) {
        return value instanceof Number number ? number.longValue() : 0L;
    }

    private OffsetDateTime toOffset(LocalDateTime value) {
        return value == null ? null
                : value.atOffset(ZoneOffset.UTC).atZoneSameInstant(USER_ZONE).toOffsetDateTime();
    }
}
