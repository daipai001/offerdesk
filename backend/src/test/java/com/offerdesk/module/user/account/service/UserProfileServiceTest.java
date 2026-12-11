package com.offerdesk.module.user.account.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.offerdesk.common.web.RequestContext;
import com.offerdesk.module.user.account.domain.dto.UserProfileUpdateRequest;
import com.offerdesk.module.user.account.domain.entity.UserProfileEntity;
import com.offerdesk.module.user.account.domain.vo.UserProfileVO;
import com.offerdesk.module.user.account.mapper.UserProfileMapper;
import com.offerdesk.module.user.account.service.impl.UserProfileServiceImpl;
import com.offerdesk.module.user.job.support.JobFamilySupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserProfileServiceTest {

    @Mock
    private UserProfileMapper profileMapper;
    @Mock
    private JobFamilySupport familySupport;

    private UserProfileServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new UserProfileServiceImpl(profileMapper, familySupport, new ObjectMapper());
        RequestContext.setUserId(9L);
        lenient().when(profileMapper.countByStatus(9L)).thenReturn(List.of());
        lenient().when(profileMapper.topAppliedFamilies(9L)).thenReturn(List.of());
        lenient().when(profileMapper.listSkillTags(9L)).thenReturn(List.of());
    }

    @AfterEach
    void tearDown() {
        RequestContext.clear();
    }

    @Test
    void getBuildsEmptyProfileWithSkillsAndBehavior() {
        when(profileMapper.findByUser(9L)).thenReturn(null);
        when(profileMapper.listSkillTags(9L)).thenReturn(List.of(
                "[\"Java\",\"java\",\"SQL\"]", "[\"Java\"]"));
        when(profileMapper.countResumeItems(9L)).thenReturn(3);
        when(profileMapper.countApplications(9L)).thenReturn(4);
        when(profileMapper.countInterviews(9L)).thenReturn(2);
        when(profileMapper.countInterviewedApplications(9L)).thenReturn(2);
        when(profileMapper.countMaturedApplications(anyLong(), any())).thenReturn(4);
        when(profileMapper.countMaturedInterviewedApplications(anyLong(), any())).thenReturn(2);
        when(profileMapper.countMaturedOffers(anyLong(), any())).thenReturn(1);
        when(profileMapper.countByStatus(9L)).thenReturn(List.of(
                Map.of("status", "OFFER", "count", 1L),
                Map.of("status", "REJECTED", "count", 1L),
                Map.of("status", "WITHDRAWN", "count", 1L)));
        when(profileMapper.topAppliedFamilies(9L)).thenReturn(
                List.of(Map.of("family", "TECH", "count", 2L)));
        when(familySupport.textOf("TECH")).thenReturn("技术");

        UserProfileVO profile = service.get();

        assertEquals("9", profile.userId());
        assertEquals(3, profile.stats().resumeItems());
        assertEquals(2, profile.skills().size());
        assertEquals("Java", profile.skills().get(0).name());
        assertEquals(3, profile.skills().get(0).count());
        assertEquals(4, profile.behavior().applications());
        assertEquals(1, profile.behavior().offers());
        assertEquals(1, profile.behavior().rejections());
        assertEquals(1, profile.behavior().withdrawn());
        assertEquals(50, profile.behavior().interviewRate());
        assertEquals(25, profile.behavior().offerRate());
        assertEquals("技术", profile.behavior().topFamilies().get(0).text());
        assertNull(profile.updatedAt());
    }

    @Test
    void updateNormalizesListsAndRoundsExperience() {
        when(profileMapper.findByUser(9L)).thenReturn(null);

        service.update(new UserProfileUpdateRequest(
                new BigDecimal("2.34"), "BACHELOR",
                List.of(" 广州 ", "广州", ""), "20-30K",
                List.of("TECH", "TECH", "产品"), "MID",
                null, null, null));

        ArgumentCaptor<UserProfileEntity> captor = ArgumentCaptor.forClass(UserProfileEntity.class);
        verify(profileMapper).upsert(captor.capture());
        UserProfileEntity saved = captor.getValue();
        assertEquals(9L, saved.userId);
        assertEquals(new BigDecimal("2.3"), saved.yearsExperience);
        assertEquals("BACHELOR", saved.highestDegree);
        assertEquals("[\"广州\"]", saved.targetCities);
        assertEquals("20-30K", saved.expectedSalary);
        assertEquals("[\"TECH\",\"产品\"]", saved.targetFamilies);
        assertEquals("MID", saved.seniority);
    }

    @Test
    void updateClearsFieldsWhenRequested() {
        UserProfileEntity existing = new UserProfileEntity();
        existing.userId = 9L;
        existing.yearsExperience = BigDecimal.ONE;
        existing.highestDegree = "MASTER";
        existing.seniority = "SENIOR";
        existing.updatedAt = LocalDateTime.of(2026, 12, 1, 10, 0);
        when(profileMapper.findByUser(9L)).thenReturn(existing);

        service.update(new UserProfileUpdateRequest(
                null, null, null, null, null, null,
                true, true, true));

        ArgumentCaptor<UserProfileEntity> captor = ArgumentCaptor.forClass(UserProfileEntity.class);
        verify(profileMapper).upsert(captor.capture());
        assertNull(captor.getValue().yearsExperience);
        assertNull(captor.getValue().highestDegree);
        assertNull(captor.getValue().seniority);
        assertTrue(captor.getValue().userId == 9L);
    }
}
