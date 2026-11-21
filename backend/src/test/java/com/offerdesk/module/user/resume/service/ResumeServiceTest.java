package com.offerdesk.module.user.resume.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.offerdesk.common.api.BizException;
import com.offerdesk.common.web.RequestContext;
import com.offerdesk.module.user.resume.domain.dto.ResumeImportItem;
import com.offerdesk.module.user.resume.domain.dto.ResumeItemCreateRequest;
import com.offerdesk.module.user.resume.domain.entity.ResumeEntity;
import com.offerdesk.module.user.resume.domain.entity.ResumeItemEntity;
import com.offerdesk.module.user.resume.domain.entity.ResumeVersionEntity;
import com.offerdesk.module.user.resume.mapper.ResumeMapper;
import com.offerdesk.module.user.account.mapper.UserMapper;
import com.offerdesk.module.user.resume.domain.vo.ResumeBatchDeleteResponse;
import com.offerdesk.module.user.resume.domain.vo.ResumeDeleteResponse;
import com.offerdesk.module.user.resume.domain.vo.ResumeItemMutationResponse;
import com.offerdesk.module.user.resume.domain.vo.ResumeVersionVO;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.Mock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import com.offerdesk.module.user.resume.service.impl.ResumeServiceImpl;

@ExtendWith(MockitoExtension.class)
class ResumeServiceTest {

    @Mock
    private ResumeMapper resumeMapper;
    @Mock
    private UserMapper userMapper;

    private ResumeServiceImpl resumeService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        resumeService = new ResumeServiceImpl(resumeMapper, userMapper, objectMapper);
        RequestContext.setUserId(9L);
    }

    @AfterEach
    void tearDown() {
        RequestContext.clear();
    }

    @Test
    void createResumeRejectsWhenLimitReached() {
        when(userMapper.lockById(9L)).thenReturn(9L);
        when(resumeMapper.countResumes(9L)).thenReturn(3);

        assertThrows(BizException.class, () -> resumeService.createResume("第四份简历"));
        verify(resumeMapper, never()).insertResume(any());
    }

    @Test
    void deleteBatchSyncsActiveVersionForEveryResume() {
        ResumeItemEntity first = item(101L, 1L);
        ResumeItemEntity second = item(102L, 2L);
        when(resumeMapper.findItem(9L, 101L)).thenReturn(first);
        when(resumeMapper.findItem(9L, 102L)).thenReturn(second);
        when(resumeMapper.softDeleteItem(9L, 101L)).thenReturn(1);
        when(resumeMapper.softDeleteItem(9L, 102L)).thenReturn(1);

        ResumeVersionEntity activeOne = version(500L, 1L, "v1", "[]", true);
        ResumeVersionEntity activeTwo = version(501L, 2L, "v1", "[]", true);
        when(resumeMapper.findDefaultVersion(9L, 1L)).thenReturn(activeOne);
        when(resumeMapper.findDefaultVersion(9L, 2L)).thenReturn(activeTwo);
        when(resumeMapper.lockResume(9L, 1L)).thenReturn(1L);
        when(resumeMapper.lockResume(9L, 2L)).thenReturn(2L);
        when(resumeMapper.listItems(9L, 1L)).thenReturn(List.of());
        when(resumeMapper.listItems(9L, 2L)).thenReturn(List.of());
        when(resumeMapper.updateVersionSnapshot(eq(9L), anyLong(), anyString())).thenReturn(1);
        when(resumeMapper.findVersion(9L, 500L)).thenReturn(activeOne);
        when(resumeMapper.findVersion(9L, 501L)).thenReturn(activeTwo);

        ResumeBatchDeleteResponse result = resumeService.deleteBatch(List.of("101", "102"));

        assertEquals(2, result.deleted());
        verify(resumeMapper).updateVersionSnapshot(eq(9L), eq(500L), anyString());
        verify(resumeMapper).updateVersionSnapshot(eq(9L), eq(501L), anyString());
        verify(resumeMapper, never()).insertVersion(any());
        verify(resumeMapper).touchResume(9L, 1L);
        verify(resumeMapper).touchResume(9L, 2L);
    }

    @Test
    void createSyncsActiveVersionWithoutCreatingNewVersion() {
        when(resumeMapper.findCurrentResume(9L)).thenReturn(resume(1L));
        when(resumeMapper.insertItem(any())).thenAnswer(invocation -> {
            ResumeItemEntity item = invocation.getArgument(0);
            item.id = 101L;
            return 1;
        });
        when(resumeMapper.findItem(9L, 101L)).thenReturn(item(101L, 1L));
        ResumeVersionEntity active = version(500L, 1L, "v1", "[]", true);
        when(resumeMapper.findDefaultVersion(9L, 1L)).thenReturn(active);
        when(resumeMapper.lockResume(9L, 1L)).thenReturn(1L);
        when(resumeMapper.listItems(9L, 1L)).thenReturn(List.of(item(101L, 1L)));
        when(resumeMapper.updateVersionSnapshot(eq(9L), eq(500L), anyString())).thenReturn(1);
        when(resumeMapper.findVersion(9L, 500L)).thenReturn(active);

        ResumeItemMutationResponse result = resumeService.create(
                new ResumeItemCreateRequest("PROJECT", "项目", "内容", null, List.of("Java")));

        assertEquals("500", result.snapshotId());
        verify(resumeMapper).updateVersionSnapshot(eq(9L), eq(500L), anyString());
        verify(resumeMapper, never()).insertVersion(any());
    }

    @Test
    void importItemsSyncsActiveVersion() {
        when(resumeMapper.findResume(9L, 2L)).thenReturn(resume(2L));
        ResumeVersionEntity active = version(700L, 2L, "v1", "[]", true);
        when(resumeMapper.findDefaultVersion(9L, 2L)).thenReturn(active);
        when(resumeMapper.lockResume(9L, 2L)).thenReturn(2L);
        when(resumeMapper.listItems(9L, 2L)).thenReturn(List.of(item(201L, 2L)));
        when(resumeMapper.updateVersionSnapshot(eq(9L), eq(700L), anyString())).thenReturn(1);
        when(resumeMapper.findVersion(9L, 700L)).thenReturn(active);

        ResumeVersionEntity version = resumeService.importItems(9L, 2L,
                List.of(new ResumeImportItem("PROJECT", "项目", "内容", null, List.of())));

        assertEquals(700L, version.id);
        assertEquals(2L, version.resumeId);
        verify(resumeMapper).insertItem(any());
        verify(resumeMapper, never()).insertVersion(any());
    }

    @Test
    void switchVersionSyncsCurrentEditsAndLoadsTargetSnapshot() throws Exception {
        ResumeVersionEntity target = version(50L, 1L, "v2", snapshot(
                Map.of("category", "PROJECT", "title", "目标项目", "content", "目标内容"),
                Map.of("category", "SKILL", "title", "技能清单", "content", "Java、MySQL")), false);
        ResumeVersionEntity current = version(40L, 1L, "v1", "[]", true);
        when(resumeMapper.findActiveVersion(9L, 50L)).thenReturn(target);
        when(resumeMapper.lockResume(9L, 1L)).thenReturn(1L);
        when(resumeMapper.findDefaultVersion(9L, 1L)).thenReturn(current);
        when(resumeMapper.listItems(9L, 1L)).thenReturn(List.of(item(101L, 1L)));
        when(resumeMapper.updateVersionSnapshot(eq(9L), eq(40L), anyString())).thenReturn(1);
        when(resumeMapper.insertItem(any())).thenAnswer(invocation -> {
            ResumeItemEntity item = invocation.getArgument(0);
            item.id = 300L;
            return 1;
        });
        when(resumeMapper.markVersionDefault(9L, 1L, 50L)).thenReturn(1);
        when(resumeMapper.markCurrentResume(9L, 1L)).thenReturn(1);
        when(resumeMapper.findVersion(9L, 50L)).thenReturn(target);

        ResumeVersionVO result = resumeService.switchVersion(50L);

        assertEquals("v2", result.name());
        assertEquals(2, result.itemCount());
        // 先保存当前版本的编辑，再加载目标版本
        verify(resumeMapper).updateVersionSnapshot(eq(9L), eq(40L), anyString());
        verify(resumeMapper).softDeleteItemsByResume(9L, 1L);
        verify(resumeMapper, times(2)).insertItem(any());
        verify(resumeMapper).clearDefault(9L, 1L);
        verify(resumeMapper).markVersionDefault(9L, 1L, 50L);
        verify(resumeMapper).clearCurrentResume(9L);
        verify(resumeMapper).markCurrentResume(9L, 1L);
    }

    @Test
    void overwriteCurrentVersionReplacesSnapshotAndItems() throws Exception {
        String updatedSnapshot = snapshot(
                Map.of("id", "1", "category", "PROJECT", "title", "改写项目", "content", "改写内容"));
        ResumeVersionEntity current = version(79L, 1L, "定制版", updatedSnapshot, true);
        when(resumeMapper.findActiveVersion(9L, 79L)).thenReturn(current);
        when(resumeMapper.lockResume(9L, 1L)).thenReturn(1L);
        when(resumeMapper.updateVersionSnapshot(eq(9L), eq(79L), anyString())).thenReturn(1);
        when(resumeMapper.insertItem(any())).thenAnswer(invocation -> {
            ResumeItemEntity item = invocation.getArgument(0);
            item.id = 300L;
            return 1;
        });
        when(resumeMapper.findVersion(9L, 79L)).thenReturn(current);

        ResumeVersionVO result = resumeService.overwriteVersionSnapshot(79L, updatedSnapshot);

        assertEquals("79", result.id());
        assertEquals("定制版", result.name());
        verify(resumeMapper).updateVersionSnapshot(eq(9L), eq(79L), eq(updatedSnapshot));
        verify(resumeMapper).softDeleteItemsByResume(9L, 1L);
        verify(resumeMapper, times(1)).insertItem(any());
        verify(resumeMapper, never()).insertVersion(any());
        verify(resumeMapper).touchResume(9L, 1L);
    }

    @Test
    void overwriteVersionKeepsItemsWhenTargetIsNotCurrent() throws Exception {
        String updatedSnapshot = "[]";
        ResumeVersionEntity historical = version(80L, 1L, "v2", updatedSnapshot, false);
        when(resumeMapper.findActiveVersion(9L, 80L)).thenReturn(historical);
        when(resumeMapper.lockResume(9L, 1L)).thenReturn(1L);
        when(resumeMapper.updateVersionSnapshot(eq(9L), eq(80L), anyString())).thenReturn(1);
        when(resumeMapper.findVersion(9L, 80L)).thenReturn(historical);

        resumeService.overwriteVersionSnapshot(80L, updatedSnapshot);

        verify(resumeMapper).updateVersionSnapshot(eq(9L), eq(80L), eq(updatedSnapshot));
        verify(resumeMapper, never()).softDeleteItemsByResume(anyLong(), anyLong());
        verify(resumeMapper, never()).insertItem(any());
    }

    @Test
    void createVersionRejectsWhenThreeVersionsExist() {
        when(resumeMapper.findCurrentResume(9L)).thenReturn(resume(1L));
        when(resumeMapper.lockResume(9L, 1L)).thenReturn(1L);
        when(resumeMapper.countVersions(9L, 1L)).thenReturn(3);

        assertThrows(BizException.class, () -> resumeService.createVersion());
        verify(resumeMapper, never()).insertVersion(any());
    }

    @Test
    void createVersionSkipsArchivedVersionName() {
        when(resumeMapper.findCurrentResume(9L)).thenReturn(resume(1L));
        when(resumeMapper.lockResume(9L, 1L)).thenReturn(1L);
        when(resumeMapper.countVersions(9L, 1L)).thenReturn(0);
        when(resumeMapper.listItems(9L, 1L)).thenReturn(List.of());
        when(resumeMapper.findDefaultVersion(9L, 1L)).thenReturn(null);
        // 历史数据里可能存在已归档但仍叫 v1 的行；新版本必须避开它
        when(resumeMapper.listVersionNames(9L, 1L)).thenReturn(List.of("v1"));
        when(resumeMapper.insertVersion(any())).thenAnswer(invocation -> {
            ResumeVersionEntity version = invocation.getArgument(0);
            version.id = 600L;
            version.itemSnapshot = "[]";
            version.createdAt = java.time.LocalDateTime.now();
            return 1;
        });

        resumeService.createVersion();

        ArgumentCaptor<ResumeVersionEntity> captor = ArgumentCaptor.forClass(ResumeVersionEntity.class);
        verify(resumeMapper).insertVersion(captor.capture());
        assertEquals("v2", captor.getValue().name);
    }

    @Test
    void deleteVersionRejectsActiveVersion() {
        ResumeVersionEntity active = version(50L, 1L, "v1", "[]", true);
        when(resumeMapper.findVersion(9L, 50L)).thenReturn(active);

        assertThrows(BizException.class, () -> resumeService.deleteVersion(50L));
        verify(resumeMapper, never()).archiveVersion(anyLong(), anyLong());
    }

    @Test
    void deleteVersionArchivesHistoricalVersion() {
        ResumeVersionEntity historical = version(50L, 1L, "v2", "[]", false);
        when(resumeMapper.findVersion(9L, 50L)).thenReturn(historical);
        when(resumeMapper.archiveVersion(9L, 50L)).thenReturn(1);

        ResumeDeleteResponse result = resumeService.deleteVersion(50L);

        assertTrue(result.deleted());
        verify(resumeMapper).archiveVersion(9L, 50L);
        verify(resumeMapper).touchResume(9L, 1L);
    }

    private String snapshot(Map<String, Object>... items) throws Exception {
        return objectMapper.writeValueAsString(List.of(items));
    }

    private ResumeEntity resume(long id) {
        ResumeEntity resume = new ResumeEntity();
        resume.id = id;
        resume.userId = 9L;
        resume.name = "简历 " + id;
        resume.isCurrent = true;
        return resume;
    }

    private ResumeVersionEntity version(long id, long resumeId, String name, String snapshot, boolean isDefault) {
        ResumeVersionEntity version = new ResumeVersionEntity();
        version.id = id;
        version.userId = 9L;
        version.resumeId = resumeId;
        version.name = name;
        version.itemSnapshot = snapshot;
        version.isDefault = isDefault;
        return version;
    }

    private ResumeItemEntity item(long id, long resumeId) {
        ResumeItemEntity item = new ResumeItemEntity();
        item.id = id;
        item.userId = 9L;
        item.resumeId = resumeId;
        item.category = "PROJECT";
        item.title = "项目";
        item.content = "内容";
        item.skillTags = "[\"Java\"]";
        item.rawTags = "[\"Java\"]";
        item.version = 1;
        return item;
    }
}
