package com.offerdesk.module.user.job.service;

import com.offerdesk.module.user.job.domain.entity.JobCapabilityExtractionEntity;
import com.offerdesk.module.user.job.domain.entity.JobEntity;
import com.offerdesk.module.user.job.domain.entity.RequirementEntity;
import com.offerdesk.module.user.job.mapper.JobCapabilityExtractionMapper;
import com.offerdesk.module.user.job.mapper.JobMapper;
import com.offerdesk.module.user.job.mapper.RequirementMapper;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.Mock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import com.offerdesk.module.user.career.service.CareerMarketService;

/** 私人岗位能力抽取：并列选项降为加分，普通要求保留必须。 */
@ExtendWith(MockitoExtension.class)
class JobCapabilityExtractionServiceTest {

    @Mock
    private RequirementMapper requirementMapper;
    @Mock
    private JobCapabilityExtractionMapper extractionMapper;
    @Mock
    private CareerMarketService careerMarketService;
    @Mock
    private JobMapper jobMapper;

    private JobCapabilityExtractionService service;

    @BeforeEach
    void setUp() {
        service = new JobCapabilityExtractionService(requirementMapper, extractionMapper,
                careerMarketService, jobMapper);
    }

    @Test
    void alternativeRequirementDowngradesAllMatchedCapabilities() {
        when(requirementMapper.listByJob(58L, 79L)).thenReturn(List.of(
                requirement(1L, "熟悉 Python 或 Java", 3)));
        when(careerMarketService.matchCapabilitiesPerText(anyList()))
                .thenReturn(List.of(Map.of(1L, 1, 2L, 1)));

        service.extract(58L, 79L);

        List<JobCapabilityExtractionEntity> rows = captureRows();
        assertEquals(2, rows.size());
        assertEquals(1, rows.get(0).importance);
        assertEquals(1, rows.get(1).importance);
    }

    @Test
    void normalRequirementKeepsMustImportance() {
        when(requirementMapper.listByJob(58L, 79L)).thenReturn(List.of(
                requirement(1L, "熟悉 Java、MySQL", 3)));
        when(careerMarketService.matchCapabilitiesPerText(anyList()))
                .thenReturn(List.of(Map.of(1L, 1, 2L, 1)));

        service.extract(58L, 79L);

        List<JobCapabilityExtractionEntity> rows = captureRows();
        assertEquals(2, rows.size());
        assertEquals(3, rows.get(0).importance);
        assertEquals(3, rows.get(1).importance);
        assertEquals("RULE", rows.get(0).source);
    }

    @Test
    void aiParsedJobMarksCapabilitiesAsAiSource() {
        when(requirementMapper.listByJob(58L, 79L)).thenReturn(List.of(
                requirement(1L, "熟悉 Java", 3)));
        when(careerMarketService.matchCapabilitiesPerText(anyList()))
                .thenReturn(List.of(Map.of(1L, 1)));
        JobEntity job = new JobEntity();
        job.id = 79L;
        job.parseEngine = "LLM";
        when(jobMapper.findById(58L, 79L)).thenReturn(job);

        service.extract(58L, 79L);

        List<JobCapabilityExtractionEntity> rows = captureRows();
        assertEquals(1, rows.size());
        assertEquals("AI", rows.get(0).source);
    }

    @SuppressWarnings("unchecked")
    private List<JobCapabilityExtractionEntity> captureRows() {
        ArgumentCaptor<List<JobCapabilityExtractionEntity>> captor =
                ArgumentCaptor.forClass(List.class);
        verify(extractionMapper).insertBatch(captor.capture());
        return captor.getValue();
    }

    private static RequirementEntity requirement(long id, String content, int weight) {
        RequirementEntity entity = new RequirementEntity();
        entity.id = id;
        entity.userId = 58L;
        entity.jobId = 79L;
        entity.content = content;
        entity.weight = weight;
        entity.confidence = BigDecimal.valueOf(0.95);
        return entity;
    }
}
