package com.offerdesk.module.user.career.service;

import com.offerdesk.module.user.capability.domain.entity.CapabilityAliasEntity;
import com.offerdesk.module.user.career.mapper.CareerMarketMapper;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CareerMarketServiceMatchTest {

    @Test
    void aliasesUseBoundariesAndMatchChineseTerms() {
        CareerMarketMapper mapper = mock(CareerMarketMapper.class);
        when(mapper.listAliases()).thenReturn(List.of(
                alias(1L, "java", "Java"),
                alias(2L, "javascript", "JavaScript"),
                alias(3L, "springboot", "Spring Boot"),
                alias(4L, "沟通", "沟通协作")));
        when(mapper.listCapabilities()).thenReturn(List.of(
                alias(1L, "java", "Java"),
                alias(2L, "javascript", "JavaScript"),
                alias(3L, "spring boot", "Spring Boot"),
                alias(4L, "沟通协作", "沟通协作")));
        CareerMarketService service = new CareerMarketService(mapper, mock(PlatformTransactionManager.class));

        List<Map<Long, Integer>> result = service.matchCapabilitiesPerText(
                List.of("Java开发", "JavaScript开发", "SpringBoot开发", "沟通协作"));

        assertThat(result.get(0)).containsKey(1L).doesNotContainKey(2L);
        assertThat(result.get(1)).containsKey(2L).doesNotContainKey(1L);
        assertThat(result.get(2)).containsKey(3L);
        assertThat(result.get(3)).containsKey(4L);
    }

    private static CapabilityAliasEntity alias(long id, String alias, String name) {
        CapabilityAliasEntity entity = new CapabilityAliasEntity();
        entity.capabilityId = id;
        entity.normalizedAlias = alias;
        entity.name = name;
        return entity;
    }
}
