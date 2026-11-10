package com.offerdesk.module.user.career.service;

import com.offerdesk.module.user.career.domain.entity.CareerCapabilityStatRow;
import com.offerdesk.module.user.career.domain.entity.CareerTitleClusterEntity;
import com.offerdesk.module.user.career.mapper.CareerMarketMapper;
import com.offerdesk.module.user.career.domain.vo.CareerCapabilitySet;
import com.offerdesk.module.user.career.domain.vo.CareerCapabilityStat;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.Test;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.Mock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

/** 公共岗位能力读取：按标题簇 → 方向 → 职业大类 → 基线逐级兜底。 */
@ExtendWith(MockitoExtension.class)
class CareerMarketQueryServiceTest {

    @Mock
    private CareerMarketMapper mapper;

    private CareerMarketQueryService service;

    @BeforeEach
    void setUp() {
        service = new CareerMarketQueryService(mapper);
    }

    @Test
    void fallsBackToBaselineWhenSamplesBelowThreshold() {
        when(mapper.findClusterById(1L)).thenReturn(cluster(1L, "TECH", "BACKEND", 3));
        when(mapper.countDirectionSamples("BACKEND")).thenReturn(3);
        when(mapper.countFamilySamples("TECH")).thenReturn(8);
        when(mapper.listBaselineCapabilities("BACKEND")).thenReturn(List.of(
                row("java", "Java", "CORE", null, null, null),
                row("mysql", "MySQL", "IMPORTANT", null, null, null)));

        CareerCapabilitySet result = service.resolve(1L, null, null);

        assertEquals("BASELINE", result.scope());
        assertEquals("BASELINE", result.source());
        assertEquals(3, result.sampleCount());
        assertEquals(List.of("java", "mysql"), codes(result));
    }

    @Test
    void prefersObservedClusterAndSupplementsMissingBaseline() {
        when(mapper.findClusterById(1L)).thenReturn(cluster(1L, "TECH", "BACKEND", 12));
        when(mapper.listClusterCapabilities(1L)).thenReturn(List.of(
                row("java", "Java", "CORE", 12, 12, new BigDecimal("1.0000"))));
        when(mapper.listBaselineCapabilities("BACKEND")).thenReturn(List.of(
                row("java", "Java", "CORE", null, null, null),
                row("mysql", "MySQL", "IMPORTANT", null, null, null)));

        CareerCapabilitySet result = service.resolve(1L, null, null);

        assertEquals("CLUSTER", result.scope());
        assertEquals("OBSERVED", result.source());
        assertEquals(12, result.sampleCount());
        assertEquals(List.of("java", "mysql"), codes(result));
        assertEquals("OBSERVED", result.capabilities().get(0).source());
        assertEquals(new BigDecimal("1.0000"), result.capabilities().get(0).mustRatio());
        assertEquals("BASELINE", result.capabilities().get(1).source());
    }

    @Test
    void usesDirectionWhenClusterIsSmall() {
        when(mapper.findClusterById(1L)).thenReturn(cluster(1L, "TECH", "BACKEND", 2));
        when(mapper.countDirectionSamples("BACKEND")).thenReturn(15);
        when(mapper.listDirectionCapabilities("BACKEND")).thenReturn(List.of(
                row("java", "Java", "CORE", 15, 15, new BigDecimal("1.0000"))));
        when(mapper.listBaselineCapabilities("BACKEND")).thenReturn(List.of());

        CareerCapabilitySet result = service.resolve(1L, null, null);

        assertEquals("DIRECTION", result.scope());
        assertEquals(15, result.sampleCount());
        assertEquals(List.of("java"), codes(result));
    }

    @Test
    void usesFamilyWhenNoDirection() {
        when(mapper.countFamilySamples("MARKETING_SALES")).thenReturn(11);
        when(mapper.listFamilyCapabilities("MARKETING_SALES")).thenReturn(List.of(
                row("sales", "销售与客户开发", "CORE", 11, 11, new BigDecimal("1.0000"))));
        when(mapper.listBaselineCapabilities("MARKETING_SALES")).thenReturn(List.of());

        CareerCapabilitySet result = service.resolve(null, "MARKETING_SALES", null);

        assertEquals("FAMILY", result.scope());
        assertEquals(11, result.sampleCount());
        assertEquals(List.of("sales"), codes(result));
    }

    @Test
    void returnsJobReferenceWhenNothingIsAvailable() {
        CareerCapabilitySet result = service.resolve(null, null, null);

        assertEquals("JOB_REFERENCE", result.scope());
        assertTrue(result.capabilities().isEmpty());
    }

    private static CareerTitleClusterEntity cluster(long id, String family, String direction,
            int sampleCount) {
        CareerTitleClusterEntity entity = new CareerTitleClusterEntity();
        entity.id = id;
        entity.familyCode = family;
        entity.directionCode = direction;
        entity.sampleCount = sampleCount;
        return entity;
    }

    private static CareerCapabilityStatRow row(String code, String name, String tier,
            Integer sampleCount, Integer mustCount, BigDecimal frequency) {
        CareerCapabilityStatRow row = new CareerCapabilityStatRow();
        row.code = code;
        row.name = name;
        row.tier = tier;
        row.sampleCount = sampleCount;
        row.mustCount = mustCount;
        row.frequency = frequency;
        return row;
    }

    private static List<String> codes(CareerCapabilitySet set) {
        return set.capabilities().stream().map(CareerCapabilityStat::code).toList();
    }
}
