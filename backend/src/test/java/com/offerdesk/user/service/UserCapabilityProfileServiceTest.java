package com.offerdesk.user.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

import com.offerdesk.user.entity.CapabilityEntity;
import com.offerdesk.user.entity.ResumeEntity;
import com.offerdesk.user.entity.ResumeItemEntity;
import com.offerdesk.user.mapper.CareerMarketMapper;
import com.offerdesk.user.mapper.ResumeMapper;
import com.offerdesk.user.vo.UserCapabilityProfileVO;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** 简历能力画像：按条目去重、项目指标提升证据等级。 */
@ExtendWith(MockitoExtension.class)
class UserCapabilityProfileServiceTest {

    @Mock
    private ResumeMapper resumeMapper;

    @Mock
    private CareerMarketMapper careerMarketMapper;

    @Mock
    private CareerMarketService careerMarketService;

    private UserCapabilityProfileService service;

    @BeforeEach
    void setUp() {
        service = new UserCapabilityProfileService(resumeMapper, careerMarketMapper, careerMarketService);
    }

    @Test
    void aggregatesEvidenceWithoutDuplicatingSameItem() {
        ResumeEntity resume = new ResumeEntity();
        resume.id = 21L;
        resume.name = "我的简历";
        when(resumeMapper.findCurrentResume(58L)).thenReturn(resume);

        ResumeItemEntity project = item("PROJECT", "校园小程序", "负责前端与接口联调", "首屏提升 40%");
        ResumeItemEntity skill = item("SKILL", "技能清单", "Java、MySQL、Redis", null);
        when(resumeMapper.listItems(58L, 21L)).thenReturn(List.of(project, skill));

        when(careerMarketService.matchCapabilitiesPerText(org.mockito.ArgumentMatchers.anyList()))
                .thenReturn(List.of(Map.of(1L, 1, 2L, 1), Map.of(1L, 1, 3L, 1)));
        when(careerMarketMapper.listCapabilityCatalog()).thenReturn(List.of(
                capability(1L, "java", "Java"),
                capability(2L, "mysql", "MySQL"),
                capability(3L, "redis", "Redis")));

        UserCapabilityProfileVO profile = service.profile(58L);

        assertEquals("我的简历", profile.resumeName());
        assertEquals(2, profile.itemCount());
        assertEquals(3, profile.evidenceCount());
        assertEquals(3, profile.capabilities().size());
        var java = profile.capabilities().stream()
                .filter(item -> item.code().equals("java")).findFirst().orElseThrow();
        assertEquals(2, java.evidenceCount());
        assertEquals("STRONG", java.evidenceLevel());
        assertTrue(java.confidence().doubleValue() >= 0.9);
    }

    private static ResumeItemEntity item(String category, String title, String content, String metrics) {
        ResumeItemEntity item = new ResumeItemEntity();
        item.category = category;
        item.title = title;
        item.content = content;
        item.metrics = metrics;
        item.skillTags = "[]";
        return item;
    }

    private static CapabilityEntity capability(long id, String code, String name) {
        CapabilityEntity entity = new CapabilityEntity();
        entity.id = id;
        entity.code = code;
        entity.name = name;
        return entity;
    }
}
