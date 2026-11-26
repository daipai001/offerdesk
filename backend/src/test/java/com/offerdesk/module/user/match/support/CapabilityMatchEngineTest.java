package com.offerdesk.module.user.match.support;

import com.offerdesk.module.user.capability.domain.entity.CapabilityEntity;
import com.offerdesk.module.user.job.domain.entity.RequirementEntity;
import com.offerdesk.module.user.career.service.CareerMarketService;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CapabilityMatchEngineTest {

    @Test
    void matchesRequirementsAgainstEvidenceCapabilities() {
        CareerMarketService careerMarketService = mock(CareerMarketService.class);
        when(careerMarketService.matchCapabilitiesPerText(anyList())).thenReturn(List.of(
                Map.of(1L, 1, 2L, 1),
                Map.of(3L, 1),
                Map.of(),
                Map.of(1L, 1),
                Map.of(3L, 1)));
        when(careerMarketService.capabilityCatalog()).thenReturn(Map.of(
                1L, capability(1L, "java", "Java"),
                2L, capability(2L, "spring_boot", "Spring Boot"),
                3L, capability(3L, "redis", "Redis")));

        CapabilityMatchEngine engine = new CapabilityMatchEngine(careerMarketService);
        List<RequirementEntity> requirements = List.of(
                requirement(1L, "Java / Spring Boot"),
                requirement(2L, "Redis"),
                requirement(3L, "未收录的能力"));
        List<CapabilityMatchEngine.EvidenceView> evidence = List.of(
                new CapabilityMatchEngine.EvidenceView("e1", "Java 项目", "java 开发", List.of()),
                new CapabilityMatchEngine.EvidenceView("e2", "缓存项目", "redis 缓存", List.of()));

        List<CapabilityMatchEngine.RequirementMatch> matches = engine.match(requirements, evidence);

        assertThat(matches).hasSize(3);
        assertThat(matches.get(0).mapped()).isTrue();
        assertThat(matches.get(0).ratio()).isEqualTo(0.5);
        assertThat(matches.get(0).matchedNames()).containsExactly("Java");
        assertThat(matches.get(0).missingNames()).containsExactly("Spring Boot");
        assertThat(matches.get(0).evidenceItemId()).isEqualTo("e1");

        assertThat(matches.get(1).mapped()).isTrue();
        assertThat(matches.get(1).ratio()).isEqualTo(1.0);
        assertThat(matches.get(1).evidenceItemId()).isEqualTo("e2");

        assertThat(matches.get(2).mapped()).isFalse();
    }

    @Test
    void alternativeRequirementIsMetWhenAnyCapabilityHits() {
        CareerMarketService careerMarketService = mock(CareerMarketService.class);
        when(careerMarketService.matchCapabilitiesPerText(anyList())).thenReturn(List.of(
                Map.of(1L, 1, 2L, 1),
                Map.of(1L, 1)));
        when(careerMarketService.capabilityCatalog()).thenReturn(Map.of(
                1L, capability(1L, "java", "Java"),
                2L, capability(2L, "python", "Python")));

        CapabilityMatchEngine engine = new CapabilityMatchEngine(careerMarketService);
        List<CapabilityMatchEngine.RequirementMatch> matches = engine.match(
                List.of(requirement(1L, "至少一门语言（Java/Python）")),
                List.of(new CapabilityMatchEngine.EvidenceView("e1", "Java 项目", "java", List.of())));

        assertThat(matches.get(0).alternative()).isTrue();
        assertThat(matches.get(0).ratio()).isEqualTo(1.0);
        assertThat(matches.get(0).matchedNames()).containsExactly("Java");
        assertThat(matches.get(0).missingNames()).containsExactly("Python");
    }

    @Test
    void coverageIsUnionOfMultipleEvidenceItems() {
        CareerMarketService careerMarketService = mock(CareerMarketService.class);
        when(careerMarketService.matchCapabilitiesPerText(anyList())).thenReturn(List.of(
                Map.of(1L, 1, 2L, 1),
                Map.of(1L, 1),
                Map.of(2L, 1)));
        when(careerMarketService.capabilityCatalog()).thenReturn(Map.of(
                1L, capability(1L, "java", "Java"),
                2L, capability(2L, "spring_boot", "Spring Boot")));

        CapabilityMatchEngine engine = new CapabilityMatchEngine(careerMarketService);
        List<CapabilityMatchEngine.RequirementMatch> matches = engine.match(
                List.of(requirement(1L, "Java / Spring Boot")),
                List.of(new CapabilityMatchEngine.EvidenceView("e1", "Java 项目", "java", List.of()),
                        new CapabilityMatchEngine.EvidenceView("e2", "框架项目", "spring", List.of())));

        assertThat(matches.get(0).ratio()).isEqualTo(1.0);
        assertThat(matches.get(0).matchedNames()).containsExactly("Java", "Spring Boot");
        assertThat(matches.get(0).missingNames()).isEmpty();
        assertThat(matches.get(0).evidenceItemId()).isEqualTo("e1");
    }

    @Test
    void alternativeWithConjunctionDoesNotGrantFullCoverage() {
        CareerMarketService careerMarketService = mock(CareerMarketService.class);
        when(careerMarketService.matchCapabilitiesPerText(anyList())).thenReturn(List.of(
                Map.of(1L, 1, 2L, 1, 3L, 1),
                Map.of(1L, 1)));
        when(careerMarketService.capabilityCatalog()).thenReturn(Map.of(
                1L, capability(1L, "java", "Java"),
                2L, capability(2L, "python", "Python"),
                3L, capability(3L, "sql", "SQL")));

        CapabilityMatchEngine engine = new CapabilityMatchEngine(careerMarketService);
        List<CapabilityMatchEngine.RequirementMatch> matches = engine.match(
                List.of(requirement(1L, "Java 或 Python，且熟悉 SQL")),
                List.of(new CapabilityMatchEngine.EvidenceView("e1", "Java 项目", "java", List.of())));

        assertThat(matches.get(0).alternative()).isTrue();
        assertThat(matches.get(0).ratio()).isEqualTo(1.0 / 3);
        assertThat(matches.get(0).matchedNames()).containsExactly("Java");
        assertThat(matches.get(0).missingNames()).containsExactly("Python", "SQL");
    }

    private static RequirementEntity requirement(long id, String content) {
        RequirementEntity entity = new RequirementEntity();
        entity.id = id;
        entity.content = content;
        return entity;
    }

    private static CapabilityEntity capability(long id, String code, String name) {
        CapabilityEntity entity = new CapabilityEntity();
        entity.id = id;
        entity.code = code;
        entity.name = name;
        return entity;
    }
}
