package com.offerdesk.module.admin.career.service;

import com.offerdesk.common.api.BizException;
import com.offerdesk.module.admin.audit.service.AdminAuditService;
import com.offerdesk.module.admin.auth.security.AdminContext;
import com.offerdesk.module.admin.career.domain.dto.CareerAliasMergeRequest;
import com.offerdesk.module.admin.career.domain.dto.CareerClusterUpdateRequest;
import com.offerdesk.module.admin.career.domain.dto.CareerSampleUpdateRequest;
import com.offerdesk.module.admin.career.domain.entity.CareerSampleRow;
import com.offerdesk.module.admin.career.mapper.AdminCareerMapper;
import com.offerdesk.module.admin.career.service.impl.AdminCareerServiceImpl;
import com.offerdesk.module.user.career.mapper.CareerMarketMapper;
import com.offerdesk.module.user.career.service.CareerCatalogService;
import com.offerdesk.module.user.career.service.CareerMarketQueryService;
import com.offerdesk.module.user.career.service.CareerMarketService;
import com.offerdesk.module.user.job.service.JobCapabilityExtractionService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminCareerServiceTest {

    @Mock
    private CareerMarketService careerMarketService;
    @Mock
    private CareerMarketQueryService careerMarketQueryService;
    @Mock
    private CareerCatalogService careerCatalogService;
    @Mock
    private CareerMarketMapper careerMarketMapper;
    @Mock
    private AdminCareerMapper adminCareerMapper;
    @Mock
    private JobCapabilityExtractionService jobCapabilityExtractionService;
    @Mock
    private AdminAuditService adminAuditService;

    private AdminCareerServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new AdminCareerServiceImpl(careerMarketService, careerMarketQueryService,
                careerCatalogService, careerMarketMapper, adminCareerMapper,
                jobCapabilityExtractionService, adminAuditService);
        AdminContext.set(1L, 2L, "admin@test.local", List.of("SUPER_ADMIN"),
                Set.of("career.read", "career.manage"));
    }

    @AfterEach
    void tearDown() {
        AdminContext.clear();
    }

    @Test
    void listClampsLimitAndOffset() {
        when(adminCareerMapper.list("java", "TECH", null, 5, true, 100, 0))
                .thenReturn(List.of());
        when(adminCareerMapper.count("java", "TECH", null, 5, true)).thenReturn(0L);

        service.list("java", "TECH", null, 5, true, 500, -1);

        verify(adminCareerMapper).list("java", "TECH", null, 5, true, 100, 0);
    }

    @Test
    void detailRejectsMissingCluster() {
        when(adminCareerMapper.findById(9L)).thenReturn(null);

        assertThrows(BizException.class, () -> service.detail(9L));
    }

    @Test
    void mergeAliasRejectsBlankAlias() {
        assertThrows(BizException.class, () -> service.mergeAlias(
                new CareerAliasMergeRequest("  ", "JAVA"), "127.0.0.1"));
    }

    @Test
    void mergeAliasRejectsMissingTarget() {
        when(careerMarketMapper.findCapability("missing")).thenReturn(null);

        assertThrows(BizException.class, () -> service.mergeAlias(
                new CareerAliasMergeRequest("jdk", "missing"), "127.0.0.1"));
    }

    @Test
    void updateClusterRejectsMissingRow() {
        when(adminCareerMapper.findById(9L)).thenReturn(null);

        assertThrows(BizException.class, () -> service.updateCluster(9L,
                new CareerClusterUpdateRequest("TECH", null), "127.0.0.1"));
    }

    @Test
    void updateSampleRejectsInvalidStatus() {
        CareerSampleRow sample = new CareerSampleRow();
        sample.id = 3L;
        sample.clusterId = 9L;
        when(adminCareerMapper.findSampleById(3L)).thenReturn(sample);

        assertThrows(BizException.class, () -> service.updateSample(3L,
                new CareerSampleUpdateRequest("INVALID"), "127.0.0.1"));
    }

    @Test
    void mergeClusterRejectsSameSourceAndTarget() {
        assertThrows(BizException.class, () -> service.mergeCluster(9L, 9L, "127.0.0.1"));
    }
}
