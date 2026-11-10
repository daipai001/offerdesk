package com.offerdesk.module.user.match.support;

import com.offerdesk.module.user.capability.domain.entity.CapabilityEntity;
import com.offerdesk.module.user.job.domain.entity.RequirementEntity;
import com.offerdesk.module.user.career.service.CareerMarketService;
import com.offerdesk.module.user.job.support.RequirementSupport;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;

/**
 * 岗位要求 ↔ 简历证据的能力匹配。
 *
 * <p>不再使用写死在代码里的关键词表：先把 JD 要求项和简历证据都映射到
 * capability_taxonomy（别名来自 capability_aliases，运营可在后台维护），
 * 再按能力交集计算覆盖度。这样“Java”不会命中“JavaScript”，
 * “K8s / Kubernetes”“沟通协作”等别名也不需要改代码。</p>
 */
@Service
public class CapabilityMatchEngine {

    private final CareerMarketService careerMarketService;

    public CapabilityMatchEngine(CareerMarketService careerMarketService) {
        this.careerMarketService = careerMarketService;
    }

    public String aliasVersion() {
        return careerMarketService.aliasVersion();
    }

    public List<RequirementMatch> match(List<RequirementEntity> requirements, List<EvidenceView> evidence) {
        if (requirements == null || requirements.isEmpty()) {
            return List.of();
        }
        List<String> texts = new ArrayList<>(requirements.size() + evidence.size());
        for (RequirementEntity requirement : requirements) {
            texts.add(requirement.content == null ? "" : requirement.content);
        }
        for (EvidenceView item : evidence) {
            texts.add(item.text() == null ? "" : item.text());
        }

        List<Map<Long, Integer>> matches = careerMarketService.matchCapabilitiesPerText(texts);
        Map<Long, CapabilityEntity> catalog = careerMarketService.capabilityCatalog();
        List<RequirementMatch> result = new ArrayList<>(requirements.size());
        for (int index = 0; index < requirements.size(); index++) {
            Map<Long, Integer> required = index < matches.size()
                    ? matches.get(index) : Map.of();
            String content = requirements.get(index).content == null ? "" : requirements.get(index).content;
            result.add(judge(required, content, evidence, matches, requirements.size(), catalog));
        }
        return result;
    }

    private RequirementMatch judge(Map<Long, Integer> requiredCapabilities, String content,
            List<EvidenceView> evidence, List<Map<Long, Integer>> matches,
            int requirementCount, Map<Long, CapabilityEntity> catalog) {
        List<Long> requiredIds = sorted(requiredCapabilities.keySet());
        Set<Long> required = new LinkedHashSet<>(requiredIds);
        boolean alternative = RequirementSupport.isAlternative(content);
        if (required.isEmpty()) {
            return new RequirementMatch(false, alternative, List.of(), List.of(), List.of(),
                    List.of(), List.of(), 0.0, null, null);
        }

        Set<Long> bestHitIds = Set.of();
        EvidenceView bestEvidence = null;
        int bestHits = -1;
        for (int index = 0; index < evidence.size(); index++) {
            Map<Long, Integer> evidenceCapabilities = matches.size() > requirementCount + index
                    ? matches.get(requirementCount + index) : Map.of();
            Set<Long> hits = new LinkedHashSet<>(required);
            hits.retainAll(evidenceCapabilities.keySet());
            if (hits.size() > bestHits) {
                bestHits = hits.size();
                bestHitIds = hits;
                bestEvidence = evidence.get(index);
            }
        }
        if (bestHits < 0) {
            bestHits = 0;
        }

        List<Long> matchedIds = sorted(bestHitIds);
        List<Long> missingIds = new ArrayList<>(requiredIds);
        missingIds.removeAll(bestHitIds);

        List<String> requiredCodes = requiredIds.stream().map(id -> codeOf(id, catalog)).toList();
        List<String> requiredNames = requiredIds.stream().map(id -> nameOf(id, catalog)).toList();
        List<String> matchedCodes = matchedIds.stream().map(id -> codeOf(id, catalog)).toList();
        List<String> matchedNames = matchedIds.stream().map(id -> nameOf(id, catalog)).toList();
        List<String> missingNames = missingIds.stream().map(id -> nameOf(id, catalog)).toList();
        double ratio = alternative && bestHits > 0
                ? 1.0 : (double) bestHits / required.size();
        return new RequirementMatch(true, alternative, requiredCodes, requiredNames, matchedCodes,
                matchedNames, missingNames, ratio, bestEvidence == null ? null : bestEvidence.id(),
                bestEvidence == null ? null : bestEvidence.title());
    }

    private static List<Long> sorted(Set<Long> values) {
        return values.stream().sorted(Comparator.naturalOrder()).toList();
    }

    private static String codeOf(Long id, Map<Long, CapabilityEntity> catalog) {
        CapabilityEntity capability = catalog.get(id);
        return capability == null ? ("#" + id) : capability.code;
    }

    private static String nameOf(Long id, Map<Long, CapabilityEntity> catalog) {
        CapabilityEntity capability = catalog.get(id);
        return capability == null ? ("能力#" + id) : capability.name;
    }

    /** 简历侧证据文本；text 应已包含标题、正文、指标和标签。 */
    public record EvidenceView(String id, String title, String text, List<String> tags) {
    }

    /** 单条要求的能力匹配结果。mapped=false 表示字典里没有对应能力。 */
    public record RequirementMatch(boolean mapped, boolean alternative, List<String> requiredCodes,
            List<String> requiredNames, List<String> matchedCodes, List<String> matchedNames,
            List<String> missingNames, double ratio, String evidenceItemId, String evidenceTitle) {
    }
}
