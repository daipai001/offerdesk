package com.offerdesk.module.user.career.service;

import com.offerdesk.module.user.career.domain.entity.CareerDirectionRow;
import com.offerdesk.module.user.career.mapper.CareerMarketMapper;
import com.offerdesk.module.user.career.domain.vo.CareerCapabilitySet;
import com.offerdesk.module.user.career.domain.vo.CareerCapabilityStat;
import com.offerdesk.module.user.career.domain.vo.CareerDirectionCapabilitiesVO;
import com.offerdesk.module.user.career.domain.vo.CareerDirectionTreeVO;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.Test;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.Mock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;
import com.offerdesk.module.user.career.service.impl.CareerCatalogServiceImpl;

/** 用户端方向目录与标签：不泄露样本量，且核心/重要映射成中文标签。 */
@ExtendWith(MockitoExtension.class)
class CareerCatalogServiceTest {

    @Mock
    private CareerMarketMapper mapper;

    @Mock
    private CareerMarketQueryService queryService;

    private CareerCatalogServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new CareerCatalogServiceImpl(mapper, queryService);
    }

    @Test
    void buildsFamilyDirectionTree() {
        when(mapper.listDirections()).thenReturn(List.of(
                direction("TECH", "技术研发", null, "研发"), 
                direction("MARKETING_SALES", "市场与销售", null, "销售市场"),
                direction("BACKEND", "后端开发", "TECH", null)));

        CareerDirectionTreeVO tree = service.tree();

        assertEquals(2, tree.families().size());
        assertEquals("TECH", tree.families().get(0).code());
        assertEquals(1, tree.families().get(0).directions().size());
        assertEquals("BACKEND", tree.families().get(0).directions().get(0).code());
        assertEquals("TECH", tree.families().get(0).directions().get(0).familyCode());
        assertTrue(tree.families().get(1).directions().isEmpty());
    }

    @Test
    void mapsCapabilitiesToUserLabelsWithoutCounts() {
        when(mapper.findDirection("BACKEND")).thenReturn(direction("BACKEND", "后端开发", "TECH", null));
        when(mapper.findDirection("TECH")).thenReturn(direction("TECH", "技术研发", null, null));
        when(queryService.resolve(null, "TECH", "BACKEND")).thenReturn(new CareerCapabilitySet(
                "BASELINE", "TECH", "BACKEND", null, 3, "BASELINE",
                List.of(stat("java", "Java", "CORE"), stat("linux", "Linux", "IMPORTANT"))));

        CareerDirectionCapabilitiesVO result = service.capabilities("BACKEND", null);

        assertEquals("BASELINE", result.mode());
        assertTrue(result.accumulating());
        assertFalse(result.capabilities().isEmpty());
        assertEquals("核心", result.capabilities().get(0).label());
        assertEquals("重要", result.capabilities().get(1).label());
        assertEquals("后端开发", result.directionName());
        assertEquals("技术研发", result.familyName());
    }

    private static CareerDirectionRow direction(String code, String name, String parent, String desc) {
        CareerDirectionRow row = new CareerDirectionRow();
        row.code = code;
        row.name = name;
        row.parentCode = parent;
        row.description = desc;
        return row;
    }

    private static CareerCapabilityStat stat(String code, String name, String tier) {
        return new CareerCapabilityStat(code, name, tier, "BASELINE", null, null, null);
    }
}
