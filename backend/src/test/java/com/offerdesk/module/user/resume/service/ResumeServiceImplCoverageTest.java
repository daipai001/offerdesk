package com.offerdesk.module.user.resume.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.offerdesk.common.api.BizException;
import com.offerdesk.common.web.RequestContext;
import com.offerdesk.module.user.account.mapper.UserMapper;
import com.offerdesk.module.user.resume.domain.dto.ResumeImportItem;
import com.offerdesk.module.user.resume.domain.dto.ResumeItemCreateRequest;
import com.offerdesk.module.user.resume.domain.dto.ResumeItemUpdateRequest;
import com.offerdesk.module.user.resume.domain.entity.ResumeEntity;
import com.offerdesk.module.user.resume.domain.entity.ResumeItemEntity;
import com.offerdesk.module.user.resume.domain.entity.ResumeSummaryRow;
import com.offerdesk.module.user.resume.domain.entity.ResumeVersionContext;
import com.offerdesk.module.user.resume.domain.entity.ResumeVersionEntity;
import com.offerdesk.module.user.resume.mapper.ResumeMapper;
import com.offerdesk.module.user.resume.domain.vo.ResumeBatchDeleteResponse;
import com.offerdesk.module.user.resume.domain.vo.ResumeDeleteResponse;
import com.offerdesk.module.user.resume.domain.vo.ResumeItemMutationResponse;
import com.offerdesk.module.user.resume.domain.vo.ResumeResponse;
import com.offerdesk.module.user.resume.domain.vo.ResumeSummaryVO;
import com.offerdesk.module.user.resume.domain.vo.ResumeVersionDetailVO;
import com.offerdesk.module.user.resume.domain.vo.ResumeVersionVO;
import com.offerdesk.module.user.resume.service.impl.ResumeServiceImpl;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ResumeServiceImplCoverageTest {

    private static final long USER_ID = 9L;

    @Mock
    private ResumeMapper resumeMapper;
    @Mock
    private UserMapper userMapper;

    private ResumeServiceImpl service;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        service = new ResumeServiceImpl(resumeMapper, userMapper, objectMapper);
        RequestContext.setUserId(USER_ID);
    }

    @AfterEach
    void tearDown() {
        RequestContext.clear();
    }

    @Test
    void overviewCreatesCurrentResumeAndReturnsAllData() {
        ResumeEntity created = resume(1L, "我的简历", true);
        ResumeVersionEntity defaultVersion = version(50L, 1L, "v1",
                "[]", true);
        ResumeItemEntity item = item(101L, 1L);

        when(resumeMapper.findCurrentResume(USER_ID)).thenReturn(null, null);
        when(userMapper.lockById(USER_ID)).thenReturn(USER_ID);
        when(resumeMapper.listResumes(USER_ID)).thenReturn(List.of());
        when(resumeMapper.insertResume(any(ResumeEntity.class))).thenAnswer(invocation -> {
            ResumeEntity entity = invocation.getArgument(0);
            entity.id = 1L;
            return 1;
        });
        when(resumeMapper.findResume(USER_ID, 1L)).thenReturn(created);
        when(resumeMapper.listItems(USER_ID, 1L)).thenReturn(List.of(item));
        when(resumeMapper.findDefaultVersion(USER_ID, 1L)).thenReturn(defaultVersion);
        when(resumeMapper.listVersions(USER_ID, 1L)).thenReturn(List.of(defaultVersion));
        when(resumeMapper.countVersions(USER_ID, 1L)).thenReturn(2);
        ResumeSummaryRow row = new ResumeSummaryRow();
        row.id = 1L;
        row.name = "我的简历";
        row.isCurrent = true;
        row.itemCount = 1;
        row.defaultVersionId = 50L;
        row.defaultVersionName = "v1";
        row.versionCount = 2;
        row.updatedAt = LocalDateTime.of(2026, 12, 10, 2, 0);
        ResumeSummaryRow emptyRow = new ResumeSummaryRow();
        emptyRow.id = 2L;
        emptyRow.name = "备用";
        emptyRow.isCurrent = false;
        when(resumeMapper.listResumeSummaries(USER_ID)).thenReturn(List.of(row, emptyRow));

        ResumeResponse response = service.overview();

        assertNotNull(response.version());
        assertEquals("50", response.version().id());
        assertEquals("v1", response.version().name());
        assertTrue(response.version().isDefault());
        assertEquals(1, response.items().size());
        assertEquals("101", response.items().get(0).id());
        assertEquals(List.of("Java"), response.items().get(0).skillTags());
        assertEquals("2026-12-15T10:00+08:00", response.items().get(0).updatedAt().toString());
        assertEquals(1, response.versions().size());
        assertEquals("50", response.defaultVersionId());
        assertEquals("1", response.resume().id());
        assertEquals(1, response.resume().itemCount());
        assertEquals(2, response.resume().versionCount());
        assertEquals("50", response.resume().defaultVersionId());
        assertEquals(2, response.resumes().size());
        assertEquals(1, response.resumes().get(0).itemCount());
        assertEquals(0, response.resumes().get(1).itemCount());
        assertNull(response.resumes().get(1).defaultVersionId());
        assertEquals(0, response.resumes().get(1).versionCount());
        assertEquals(3, response.resumeLimit());
        verify(resumeMapper).insertResume(any(ResumeEntity.class));
    }

    @Test
    void overviewUsesExistingCurrentResumeWithoutLockingUser() {
        ResumeEntity current = resume(1L, "主简历", true);
        when(resumeMapper.findCurrentResume(USER_ID)).thenReturn(current);
        when(resumeMapper.listItems(USER_ID, 1L)).thenReturn(List.of());
        when(resumeMapper.findDefaultVersion(USER_ID, 1L)).thenReturn(null);
        when(resumeMapper.listVersions(USER_ID, 1L)).thenReturn(List.of());
        when(resumeMapper.countVersions(USER_ID, 1L)).thenReturn(0);
        when(resumeMapper.listResumeSummaries(USER_ID)).thenReturn(List.of());

        ResumeResponse response = service.overview();

        assertNull(response.version());
        assertNull(response.defaultVersionId());
        assertEquals(0, response.items().size());
        assertEquals(0, response.resume().versionCount());
        assertNull(response.resume().defaultVersionId());
        verify(userMapper, never()).lockById(anyLong());
    }

    @Test
    void currentResumeReusesRowFoundAfterLock() {
        ResumeEntity existing = resume(2L, "已有简历", true);
        when(resumeMapper.findCurrentResume(USER_ID)).thenReturn(null, existing);
        when(userMapper.lockById(USER_ID)).thenReturn(USER_ID);

        ResumeEntity result = service.currentResume(USER_ID);

        assertSame(existing, result);
        verify(resumeMapper, never()).insertResume(any());
        verify(userMapper).lockById(USER_ID);
    }

    @Test
    void currentResumeMarksFirstAvailableResumeAndSkipsFailedMark() {
        ResumeEntity first = resume(1L, "第一份", false);
        ResumeEntity second = resume(2L, "第二份", false);
        when(resumeMapper.findCurrentResume(USER_ID)).thenReturn(null, null);
        when(userMapper.lockById(USER_ID)).thenReturn(USER_ID);
        when(resumeMapper.listResumes(USER_ID)).thenReturn(List.of(first, second));
        when(resumeMapper.markCurrentResume(USER_ID, 1L)).thenReturn(0);
        when(resumeMapper.markCurrentResume(USER_ID, 2L)).thenReturn(1);
        when(resumeMapper.findResume(USER_ID, 2L)).thenReturn(second);

        ResumeEntity result = service.currentResume(USER_ID);

        assertSame(second, result);
        verify(resumeMapper).markCurrentResume(USER_ID, 1L);
        verify(resumeMapper).markCurrentResume(USER_ID, 2L);
        verify(resumeMapper, never()).insertResume(any());
    }

    @Test
    void currentResumeCreatesDefaultWhenNoUsableResumeExists() {
        ResumeEntity created = resume(3L, "我的简历", true);
        when(resumeMapper.findCurrentResume(USER_ID)).thenReturn(null, null);
        when(userMapper.lockById(USER_ID)).thenReturn(USER_ID);
        when(resumeMapper.listResumes(USER_ID)).thenReturn(List.of(resume(1L, "旧", false)));
        when(resumeMapper.markCurrentResume(USER_ID, 1L)).thenReturn(1);
        when(resumeMapper.findResume(USER_ID, 1L)).thenReturn(null);
        when(resumeMapper.insertResume(any(ResumeEntity.class))).thenAnswer(invocation -> {
            ResumeEntity entity = invocation.getArgument(0);
            entity.id = 3L;
            return 1;
        });
        when(resumeMapper.findResume(USER_ID, 3L)).thenReturn(created);

        ResumeEntity result = service.currentResume(USER_ID);

        assertSame(created, result);
        ArgumentCaptor<ResumeEntity> captor = ArgumentCaptor.forClass(ResumeEntity.class);
        verify(resumeMapper).insertResume(captor.capture());
        assertEquals("我的简历", captor.getValue().name);
        assertTrue(captor.getValue().isCurrent);
    }

    @Test
    void createResumeSuccessAndValidationFailures() {
        ResumeEntity saved = resume(2L, "新简历", true);
        when(userMapper.lockById(USER_ID)).thenReturn(USER_ID);
        when(resumeMapper.countResumes(USER_ID)).thenReturn(1);
        when(resumeMapper.countResumesByName(USER_ID, "新简历")).thenReturn(0);
        when(resumeMapper.insertResume(any(ResumeEntity.class))).thenAnswer(invocation -> {
            ResumeEntity entity = invocation.getArgument(0);
            entity.id = 2L;
            return 1;
        });
        when(resumeMapper.findResume(USER_ID, 2L)).thenReturn(saved);
        when(resumeMapper.findDefaultVersion(USER_ID, 2L)).thenReturn(null);
        when(resumeMapper.countVersions(USER_ID, 2L)).thenReturn(0);

        ResumeSummaryVO result = service.createResume(" 新简历 ");

        assertEquals("2", result.id());
        assertEquals("新简历", result.name());
        assertTrue(result.isCurrent());
        assertEquals(0, result.itemCount());
        verify(resumeMapper).clearCurrentResume(USER_ID);
        verify(resumeMapper).insertResume(any(ResumeEntity.class));

        assertThrows(BizException.class, () -> service.createResume("  "));
        assertThrows(BizException.class, () -> service.createResume("x".repeat(41)));
        when(resumeMapper.countResumesByName(USER_ID, "重复")).thenReturn(1);
        assertThrows(BizException.class, () -> service.createResume("重复"));
    }

    @Test
    void createResumeRejectsMissingUserAndResumeLimit() {
        when(userMapper.lockById(USER_ID)).thenReturn(null);
        assertThrows(BizException.class, () -> service.createResume("简历"));

        when(userMapper.lockById(USER_ID)).thenReturn(USER_ID);
        when(resumeMapper.countResumes(USER_ID)).thenReturn(3);
        assertThrows(BizException.class, () -> service.createResume("简历"));
        verify(resumeMapper, never()).insertResume(any());
    }

    @Test
    void renameResumeUpdatesNameOrSkipsWhenUnchanged() {
        ResumeEntity original = resume(2L, "旧名", true);
        ResumeEntity renamed = resume(2L, "新名", true);
        when(userMapper.lockById(USER_ID)).thenReturn(USER_ID);
        when(resumeMapper.findResume(USER_ID, 2L)).thenReturn(original, renamed);
        when(resumeMapper.countResumesByName(USER_ID, "新名")).thenReturn(0);
        when(resumeMapper.listItems(USER_ID, 2L)).thenReturn(List.of(item(101L, 2L)));
        when(resumeMapper.findDefaultVersion(USER_ID, 2L)).thenReturn(null);
        when(resumeMapper.countVersions(USER_ID, 2L)).thenReturn(1);

        ResumeSummaryVO result = service.renameResume(2L, " 新名 ");
        assertEquals("新名", result.name());
        assertEquals(1, result.itemCount());
        verify(resumeMapper).renameResume(USER_ID, 2L, "新名");

        ResumeEntity same = resume(2L, "同名", true);
        when(resumeMapper.findResume(USER_ID, 2L)).thenReturn(same);
        when(resumeMapper.listItems(USER_ID, 2L)).thenReturn(List.of());
        service.renameResume(2L, " 同名 ");
        verify(resumeMapper, times(1)).renameResume(anyLong(), anyLong(), anyString());
    }

    @Test
    void renameResumeRejectsMissingResumeAndDuplicateName() {
        when(userMapper.lockById(USER_ID)).thenReturn(USER_ID);
        when(resumeMapper.findResume(USER_ID, 2L)).thenReturn(null);
        assertThrows(BizException.class, () -> service.renameResume(2L, "新名"));

        ResumeEntity original = resume(2L, "旧名", true);
        when(resumeMapper.findResume(USER_ID, 2L)).thenReturn(original);
        when(resumeMapper.countResumesByName(USER_ID, "新名")).thenReturn(1);
        assertThrows(BizException.class, () -> service.renameResume(2L, "新名"));
        verify(resumeMapper, never()).renameResume(anyLong(), anyLong(), anyString());
    }

    @Test
    void switchResumeSuccessAndConflict() {
        ResumeEntity second = resume(2L, "第二份", true);
        when(userMapper.lockById(USER_ID)).thenReturn(USER_ID);
        when(resumeMapper.findResume(USER_ID, 2L)).thenReturn(second);
        when(resumeMapper.markCurrentResume(USER_ID, 2L)).thenReturn(1);
        when(resumeMapper.listItems(USER_ID, 2L)).thenReturn(List.of(item(101L, 2L)));
        when(resumeMapper.findDefaultVersion(USER_ID, 2L)).thenReturn(null);
        when(resumeMapper.countVersions(USER_ID, 2L)).thenReturn(1);

        ResumeSummaryVO result = service.switchResume(2L);

        assertEquals("2", result.id());
        assertEquals(1, result.itemCount());
        verify(resumeMapper).clearCurrentResume(USER_ID);
        verify(resumeMapper).markCurrentResume(USER_ID, 2L);

        when(resumeMapper.markCurrentResume(USER_ID, 2L)).thenReturn(0);
        assertThrows(BizException.class, () -> service.switchResume(2L));

        when(resumeMapper.findResume(USER_ID, 2L)).thenReturn(null);
        assertThrows(BizException.class, () -> service.switchResume(2L));
    }

    @Test
    void deleteResumeSwitchesCurrentAndKeepsNonCurrent() {
        ResumeEntity current = resume(1L, "当前", true);
        ResumeEntity remaining = resume(2L, "剩余", false);
        when(userMapper.lockById(USER_ID)).thenReturn(USER_ID);
        when(resumeMapper.findResume(USER_ID, 1L)).thenReturn(current);
        when(resumeMapper.countResumes(USER_ID)).thenReturn(2);
        when(resumeMapper.listResumes(USER_ID)).thenReturn(List.of(remaining));

        ResumeDeleteResponse result = service.deleteResume(1L);

        assertTrue(result.deleted());
        verify(resumeMapper).softDeleteResume(USER_ID, 1L);
        verify(resumeMapper).softDeleteItemsByResume(USER_ID, 1L);
        verify(resumeMapper).markCurrentResume(USER_ID, 2L);

        ResumeEntity nonCurrent = resume(2L, "非当前", false);
        when(resumeMapper.findResume(USER_ID, 2L)).thenReturn(nonCurrent);
        service.deleteResume(2L);
        verify(resumeMapper, times(1)).markCurrentResume(anyLong(), anyLong());
        verify(resumeMapper, times(1)).listResumes(USER_ID);
    }

    @Test
    void deleteResumeHandlesEmptyRemainingAndRejectsLastOrMissing() {
        ResumeEntity current = resume(1L, "当前", true);
        when(userMapper.lockById(USER_ID)).thenReturn(USER_ID);
        when(resumeMapper.findResume(USER_ID, 1L)).thenReturn(current);
        when(resumeMapper.countResumes(USER_ID)).thenReturn(2, 1);
        when(resumeMapper.listResumes(USER_ID)).thenReturn(List.of());

        assertTrue(service.deleteResume(1L).deleted());
        verify(resumeMapper, never()).markCurrentResume(anyLong(), anyLong());
        assertThrows(BizException.class, () -> service.deleteResume(1L));

        when(resumeMapper.findResume(USER_ID, 1L)).thenReturn(null);
        assertThrows(BizException.class, () -> service.deleteResume(1L));
    }

    @Test
    void createItemNormalizesTagsAndSyncsActiveVersion() {
        ResumeEntity current = resume(1L, "主简历", true);
        ResumeVersionEntity active = version(500L, 1L, "v1", "[]", true);
        when(resumeMapper.findCurrentResume(USER_ID)).thenReturn(current);
        AtomicReference<ResumeItemEntity> saved = new AtomicReference<>();
        when(resumeMapper.insertItem(any(ResumeItemEntity.class))).thenAnswer(invocation -> {
            ResumeItemEntity entity = invocation.getArgument(0);
            entity.id = 101L;
            saved.set(entity);
            return 1;
        });
        when(resumeMapper.findItem(USER_ID, 101L)).thenAnswer(invocation -> saved.get());
        when(resumeMapper.findCanonicalSkill("java")).thenReturn("Java SE");
        when(resumeMapper.findCanonicalSkill("spring")).thenReturn("");
        when(resumeMapper.findCanonicalSkill("redis")).thenReturn(null);
        when(resumeMapper.findCanonicalSkill("extra")).thenReturn("Extra Canon");
        when(resumeMapper.lockResume(USER_ID, 1L)).thenReturn(1L);
        when(resumeMapper.listItems(USER_ID, 1L)).thenAnswer(invocation -> List.of(saved.get()));
        when(resumeMapper.findDefaultVersion(USER_ID, 1L)).thenReturn(active);
        when(resumeMapper.updateVersionSnapshot(eq(USER_ID), eq(500L), anyString())).thenReturn(1);
        when(resumeMapper.findVersion(USER_ID, 500L)).thenReturn(active);

        ResumeItemMutationResponse result = service.create(new ResumeItemCreateRequest(
                " project ", " 项目 ", " 内容 ", "   ",
                List.of(" Java ", "JAVA", "Spring", "Redis", "Extra", " ", "")));

        ArgumentCaptor<ResumeItemEntity> captor = ArgumentCaptor.forClass(ResumeItemEntity.class);
        verify(resumeMapper).insertItem(captor.capture());
        assertEquals("PROJECT", captor.getValue().category);
        assertEquals("项目", captor.getValue().title);
        assertEquals("内容", captor.getValue().content);
        assertNull(captor.getValue().metrics);
        assertEquals("[\"Java SE\",\"Spring\",\"Redis\",\"Extra Canon\"]", captor.getValue().skillTags);
        assertEquals("[\"Java\",\"Spring\",\"Redis\",\"Extra\"]", captor.getValue().rawTags);
        assertEquals("500", result.snapshotId());
        assertEquals(List.of("Java SE", "Spring", "Redis", "Extra Canon"), result.skillTags());
        assertEquals(List.of("Java SE", "Spring", "Redis", "Extra Canon"), result.normalizedTags());
        assertEquals(List.of("Java", "Spring", "Redis", "Extra"), result.rawTags());
        ArgumentCaptor<String> snapshot = ArgumentCaptor.forClass(String.class);
        verify(resumeMapper).updateVersionSnapshot(eq(USER_ID), eq(500L), snapshot.capture());
        assertTrue(snapshot.getValue().contains("Java SE"));
        verify(resumeMapper).touchResume(USER_ID, 1L);
    }

    @Test
    void createItemRejectsInvalidCategoryAndCreatesVersionWhenNoActiveExists() {
        when(resumeMapper.findCurrentResume(USER_ID)).thenReturn(resume(1L, "主简历", true));
        assertThrows(BizException.class, () -> service.create(
                new ResumeItemCreateRequest("BAD", "项目", "内容", null, null)));
        verify(resumeMapper, never()).insertItem(any());

        when(resumeMapper.findCanonicalSkill("java")).thenReturn(null);
        AtomicReference<ResumeItemEntity> saved = new AtomicReference<>();
        when(resumeMapper.insertItem(any(ResumeItemEntity.class))).thenAnswer(invocation -> {
            ResumeItemEntity entity = invocation.getArgument(0);
            entity.id = 102L;
            saved.set(entity);
            return 1;
        });
        when(resumeMapper.findItem(USER_ID, 102L)).thenAnswer(invocation -> saved.get());
        when(resumeMapper.lockResume(USER_ID, 1L)).thenReturn(1L);
        when(resumeMapper.listItems(USER_ID, 1L)).thenAnswer(invocation -> List.of(saved.get()));
        when(resumeMapper.findDefaultVersion(USER_ID, 1L)).thenReturn(null);
        when(resumeMapper.listVersionNames(USER_ID, 1L)).thenReturn(List.of("v1"));
        when(resumeMapper.insertVersion(any(ResumeVersionEntity.class))).thenAnswer(invocation -> {
            ResumeVersionEntity version = invocation.getArgument(0);
            version.id = 600L;
            return 1;
        });

        ResumeItemMutationResponse result = service.create(new ResumeItemCreateRequest(
                "skill", "技能", "Java", null, List.of("Java")));

        assertEquals("600", result.snapshotId());
        ArgumentCaptor<ResumeVersionEntity> versionCaptor = ArgumentCaptor.forClass(ResumeVersionEntity.class);
        verify(resumeMapper).insertVersion(versionCaptor.capture());
        assertEquals("v2", versionCaptor.getValue().name);
        assertEquals(1L, versionCaptor.getValue().resumeId);
        assertTrue(versionCaptor.getValue().isDefault);
        verify(resumeMapper).clearDefault(USER_ID, 1L);
        verify(resumeMapper).touchResume(USER_ID, 1L);
    }

    @Test
    void updateItemUpdatesAllFieldsAndRejectsInvalidInputs() {
        ResumeItemEntity original = item(101L, 1L);
        ResumeItemEntity updated = item(101L, 1L);
        updated.category = "SKILL";
        updated.title = "新标题";
        updated.content = "新内容";
        updated.metrics = null;
        updated.skillTags = "[\"Java SE\"]";
        updated.rawTags = "[\"Java\"]";
        updated.version = 1;
        ResumeVersionEntity active = version(500L, 1L, "v1", "[]", true);

        when(resumeMapper.findItem(USER_ID, 101L)).thenReturn(original, updated);
        when(resumeMapper.updateItem(any(ResumeItemEntity.class))).thenReturn(1);
        when(resumeMapper.findCanonicalSkill("java")).thenReturn("Java SE");
        when(resumeMapper.lockResume(USER_ID, 1L)).thenReturn(1L);
        when(resumeMapper.listItems(USER_ID, 1L)).thenReturn(List.of(updated));
        when(resumeMapper.findDefaultVersion(USER_ID, 1L)).thenReturn(active);
        when(resumeMapper.updateVersionSnapshot(eq(USER_ID), eq(500L), anyString())).thenReturn(1);
        when(resumeMapper.findVersion(USER_ID, 500L)).thenReturn(active);

        ResumeItemMutationResponse result = service.update(101L, new ResumeItemUpdateRequest(
                " skill ", " 新标题 ", " 新内容 ", "   ", List.of(" Java ", "JAVA"), 1));

        ArgumentCaptor<ResumeItemEntity> captor = ArgumentCaptor.forClass(ResumeItemEntity.class);
        verify(resumeMapper).updateItem(captor.capture());
        assertEquals("SKILL", captor.getValue().category);
        assertEquals("新标题", captor.getValue().title);
        assertEquals("新内容", captor.getValue().content);
        assertNull(captor.getValue().metrics);
        assertEquals("[\"Java\"]", captor.getValue().rawTags);
        assertEquals("[\"Java SE\"]", captor.getValue().skillTags);
        assertEquals("500", result.snapshotId());
        assertEquals(List.of("Java SE"), result.skillTags());
        assertEquals(1, result.version());
        verify(resumeMapper).findVersion(USER_ID, 500L);
    }

    @Test
    void updateItemKeepsUnspecifiedFieldsAndValidatesErrors() {
        ResumeItemEntity original = item(101L, 1L);
        when(resumeMapper.findItem(USER_ID, 101L)).thenReturn(original);

        assertThrows(BizException.class, () -> service.update(101L,
                new ResumeItemUpdateRequest(null, null, null, null, null, null)));
        assertThrows(BizException.class, () -> service.update(101L,
                new ResumeItemUpdateRequest(null, null, null, null, null, 2)));
        assertThrows(BizException.class, () -> service.update(101L,
                new ResumeItemUpdateRequest("BAD", null, null, null, null, 1)));
        assertThrows(BizException.class, () -> service.update(101L,
                new ResumeItemUpdateRequest(null, "   ", null, null, null, 1)));
        assertThrows(BizException.class, () -> service.update(101L,
                new ResumeItemUpdateRequest(null, null, "   ", null, null, 1)));
        verify(resumeMapper, never()).updateItem(any());

        when(resumeMapper.findItem(USER_ID, 102L)).thenReturn(null);
        assertThrows(BizException.class, () -> service.update(102L,
                new ResumeItemUpdateRequest(null, null, null, null, null, 1)));
    }

    @Test
    void updateItemRejectsOptimisticLockConflict() {
        ResumeItemEntity original = item(101L, 1L);
        ResumeVersionEntity active = version(500L, 1L, "v1", "[]", true);
        when(resumeMapper.findItem(USER_ID, 101L)).thenReturn(original);
        when(resumeMapper.updateItem(any(ResumeItemEntity.class))).thenReturn(0);
        assertThrows(BizException.class, () -> service.update(101L,
                new ResumeItemUpdateRequest(null, "标题", null, null, null, 1)));

        when(resumeMapper.updateItem(any(ResumeItemEntity.class))).thenReturn(1);
        when(resumeMapper.findItem(USER_ID, 101L)).thenReturn(original);
        when(resumeMapper.lockResume(USER_ID, 1L)).thenReturn(1L);
        when(resumeMapper.listItems(USER_ID, 1L)).thenReturn(List.of(original));
        when(resumeMapper.findDefaultVersion(USER_ID, 1L)).thenReturn(active);
        when(resumeMapper.updateVersionSnapshot(eq(USER_ID), eq(500L), anyString())).thenReturn(0);
        assertThrows(BizException.class, () -> service.update(101L,
                new ResumeItemUpdateRequest(null, null, null, null, null, 1)));
    }

    @Test
    void deleteItemSuccessAndFailures() {
        ResumeItemEntity item = item(101L, 1L);
        ResumeVersionEntity active = version(500L, 1L, "v1", "[]", true);
        when(resumeMapper.findItem(USER_ID, 101L)).thenReturn(item);
        when(resumeMapper.softDeleteItem(USER_ID, 101L)).thenReturn(1);
        when(resumeMapper.lockResume(USER_ID, 1L)).thenReturn(1L);
        when(resumeMapper.listItems(USER_ID, 1L)).thenReturn(List.of());
        when(resumeMapper.findDefaultVersion(USER_ID, 1L)).thenReturn(active);
        when(resumeMapper.updateVersionSnapshot(eq(USER_ID), eq(500L), anyString())).thenReturn(1);
        when(resumeMapper.findVersion(USER_ID, 500L)).thenReturn(active);

        ResumeDeleteResponse result = service.delete(101L);

        assertTrue(result.deleted());
        verify(resumeMapper).softDeleteItem(USER_ID, 101L);
        verify(resumeMapper).updateVersionSnapshot(eq(USER_ID), eq(500L), anyString());

        when(resumeMapper.findItem(USER_ID, 102L)).thenReturn(null);
        assertThrows(BizException.class, () -> service.delete(102L));

        when(resumeMapper.findItem(USER_ID, 103L)).thenReturn(item(103L, 1L));
        when(resumeMapper.softDeleteItem(USER_ID, 103L)).thenReturn(0);
        assertThrows(BizException.class, () -> service.delete(103L));
    }

    @Test
    void deleteBatchSkipsInvalidAndMissingAndSyncsEachResumeOnce() {
        ResumeItemEntity first = item(101L, 2L);
        ResumeItemEntity second = item(102L, 1L);
        ResumeItemEntity failed = item(104L, 1L);
        when(resumeMapper.findItem(USER_ID, 101L)).thenReturn(first);
        when(resumeMapper.findItem(USER_ID, 102L)).thenReturn(second);
        when(resumeMapper.findItem(USER_ID, 103L)).thenReturn(null);
        when(resumeMapper.findItem(USER_ID, 104L)).thenReturn(failed);
        when(resumeMapper.softDeleteItem(USER_ID, 101L)).thenReturn(1);
        when(resumeMapper.softDeleteItem(USER_ID, 102L)).thenReturn(1);
        when(resumeMapper.softDeleteItem(USER_ID, 104L)).thenReturn(0);

        stubSyncActive(1L, 500L);
        stubSyncActive(2L, 501L);

        ResumeBatchDeleteResponse result = service.deleteBatch(
                List.of("101", "101", "abc", "102", "103", "104"));

        assertEquals(2, result.deleted());
        InOrder order = inOrder(resumeMapper);
        order.verify(resumeMapper).lockResume(USER_ID, 1L);
        order.verify(resumeMapper).lockResume(USER_ID, 2L);
        verify(resumeMapper).softDeleteItem(USER_ID, 104L);
        verify(resumeMapper, never()).softDeleteItem(USER_ID, 103L);
    }

    @Test
    void deleteBatchThrowsWhenNothingCanBeDeleted() {
        when(resumeMapper.findItem(USER_ID, 999L)).thenReturn(null);

        assertThrows(BizException.class, () -> service.deleteBatch(List.of("bad", "999")));
        assertThrows(BizException.class, () -> service.deleteBatch(List.of()));
        verify(resumeMapper, never()).updateVersionSnapshot(anyLong(), anyLong(), anyString());
    }

    @Test
    void importItemsSkipsBlankContentAndNormalizesDrafts() {
        ResumeEntity resume = resume(2L, "导入简历", true);
        ResumeVersionEntity active = version(700L, 2L, "v1", "[]", true);
        String longContent = "这是一段超过四十个字符的内容用于测试标题自动截断逻辑应该被截取到前四十个字符为止";
        String longTitle = "标".repeat(210);

        when(resumeMapper.findResume(USER_ID, 2L)).thenReturn(resume);
        when(resumeMapper.insertItem(any(ResumeItemEntity.class))).thenAnswer(invocation -> {
            ResumeItemEntity entity = invocation.getArgument(0);
            entity.id = 201L;
            return 1;
        });
        when(resumeMapper.findCanonicalSkill("java")).thenReturn("Java SE");
        when(resumeMapper.lockResume(USER_ID, 2L)).thenReturn(2L);
        when(resumeMapper.listItems(USER_ID, 2L)).thenReturn(List.of(item(201L, 2L)));
        when(resumeMapper.findDefaultVersion(USER_ID, 2L)).thenReturn(active);
        when(resumeMapper.updateVersionSnapshot(eq(USER_ID), eq(700L), anyString())).thenReturn(1);
        when(resumeMapper.findVersion(USER_ID, 700L)).thenReturn(active);

        ResumeVersionEntity result = service.importItems(USER_ID, 2L, List.of(
                new ResumeImportItem("project", null, longContent, "   ", List.of(" Java ", "JAVA")),
                new ResumeImportItem("PROJECT", "忽略", "   ", null, null),
                new ResumeImportItem("skill", longTitle, " 内容 ", "指标", null)));

        assertEquals(700L, result.id);
        ArgumentCaptor<ResumeItemEntity> captor = ArgumentCaptor.forClass(ResumeItemEntity.class);
        verify(resumeMapper, times(2)).insertItem(captor.capture());
        ResumeItemEntity first = captor.getAllValues().get(0);
        assertEquals("PROJECT", first.category);
        assertEquals(longContent.trim().substring(0, 40), first.title);
        assertEquals(longContent.trim(), first.content);
        assertNull(first.metrics);
        assertEquals("[\"Java SE\"]", first.skillTags);
        assertEquals("[\"Java\"]", first.rawTags);
        ResumeItemEntity second = captor.getAllValues().get(1);
        assertEquals("SKILL", second.category);
        assertEquals(200, second.title.length());
        assertEquals("指标", second.metrics);

        assertThrows(BizException.class, () -> service.importItems(USER_ID, 2L, List.of()));
        assertThrows(BizException.class, () -> service.importItems(USER_ID, 2L, null));
        when(resumeMapper.findResume(USER_ID, 3L)).thenReturn(null);
        assertThrows(BizException.class, () -> service.importItems(USER_ID, 3L,
                List.of(new ResumeImportItem("PROJECT", "标题", "内容", null, null))));
    }

    @Test
    void findResumeIncludingDeletedDelegates() {
        ResumeEntity resume = resume(2L, "已删除", false);
        when(resumeMapper.findResumeIncludingDeleted(USER_ID, 2L)).thenReturn(resume);

        assertSame(resume, service.findResumeIncludingDeleted(USER_ID, 2L));
    }

    @Test
    void versionDetailParsesSnapshotAndHandlesBadSnapshots() throws Exception {
        String snapshot = objectMapper.writeValueAsString(List.of(
                Map.of("id", "101", "category", "PROJECT", "title", "项目", "content", "内容",
                        "metrics", "指标", "skill_tags", List.of("Java"), "raw_tags", List.of("java"),
                        "version", 2),
                Map.of("id", "102", "category", "SKILL", "title", "技能", "content", "MySQL")));
        ResumeVersionEntity version = version(50L, 1L, "v1", snapshot, true);
        when(resumeMapper.findVersion(USER_ID, 50L)).thenReturn(version);

        ResumeVersionDetailVO detail = service.versionDetail(50L);

        assertEquals("50", detail.id());
        assertEquals("v1", detail.name());
        assertTrue(detail.isDefault());
        assertEquals(2, detail.itemCount());
        assertEquals(2, detail.items().size());
        assertEquals("101", detail.items().get(0).id());
        assertEquals("指标", detail.items().get(0).metrics());
        assertEquals(2, detail.items().get(0).version());
        assertEquals(List.of("Java"), detail.items().get(0).skillTags());
        assertEquals(List.of("java"), detail.items().get(0).rawTags());
        assertEquals("102", detail.items().get(1).id());
        assertEquals(1, detail.items().get(1).version());
        assertEquals(List.of(), detail.items().get(1).skillTags());

        ResumeVersionEntity invalidJson = version(51L, 1L, "v2", "not-json", false);
        ResumeVersionEntity nonArray = version(52L, 1L, "v3", "{\"a\":1}", false);
        when(resumeMapper.findVersion(USER_ID, 51L)).thenReturn(invalidJson);
        when(resumeMapper.findVersion(USER_ID, 52L)).thenReturn(nonArray);
        ResumeVersionDetailVO invalid = service.versionDetail(51L);
        assertEquals(0, invalid.itemCount());
        assertTrue(invalid.items().isEmpty());
        ResumeVersionDetailVO object = service.versionDetail(52L);
        assertEquals(0, object.itemCount());
        assertTrue(object.items().isEmpty());

        when(resumeMapper.findVersion(USER_ID, 99L)).thenReturn(null);
        assertThrows(BizException.class, () -> service.versionDetail(99L));
    }

    @Test
    void switchVersionSyncsCurrentAndLoadsSnapshotEdgeCases() throws Exception {
        String longContent = "  " + "内容".repeat(30);
        String snapshot = objectMapper.writeValueAsString(List.of(
                Map.of("category", " project ", "title", "  ", "content", longContent,
                        "skill_tags", List.of("Java")),
                Map.of("category", "BAD", "title", "标题", "content", " 内容 ", "metrics", "指标",
                        "skill_tags", List.of(), "raw_tags", List.of("raw")),
                Map.of("title", "无分类", "content", "内容三")));
        ResumeVersionEntity target = version(50L, 1L, "v2", snapshot, false);
        when(resumeMapper.findActiveVersion(USER_ID, 50L)).thenReturn(target);
        when(resumeMapper.lockResume(USER_ID, 1L)).thenReturn(1L);
        when(resumeMapper.findDefaultVersion(USER_ID, 1L)).thenReturn(null);
        when(resumeMapper.markVersionDefault(USER_ID, 1L, 50L)).thenReturn(1);
        when(resumeMapper.markCurrentResume(USER_ID, 1L)).thenReturn(1);
        when(resumeMapper.findVersion(USER_ID, 50L)).thenReturn(target);

        ResumeVersionVO result = service.switchVersion(50L);

        assertEquals("50", result.id());
        assertEquals("v2", result.name());
        assertEquals(3, result.itemCount());
        verify(resumeMapper).softDeleteItemsByResume(USER_ID, 1L);
        ArgumentCaptor<ResumeItemEntity> captor = ArgumentCaptor.forClass(ResumeItemEntity.class);
        verify(resumeMapper, times(3)).insertItem(captor.capture());
        ResumeItemEntity first = captor.getAllValues().get(0);
        assertEquals("PROJECT", first.category);
        assertEquals(40, first.title.length());
        assertEquals("[\"Java\"]", first.rawTags);
        ResumeItemEntity second = captor.getAllValues().get(1);
        assertEquals("PROJECT", second.category);
        assertEquals("[\"raw\"]", second.rawTags);
        assertEquals("[]", second.skillTags);
        ResumeItemEntity third = captor.getAllValues().get(2);
        assertEquals("PROJECT", third.category);
        verify(resumeMapper).clearDefault(USER_ID, 1L);
        verify(resumeMapper).markVersionDefault(USER_ID, 1L, 50L);
        verify(resumeMapper).clearCurrentResume(USER_ID);
        verify(resumeMapper).markCurrentResume(USER_ID, 1L);
        verify(resumeMapper).touchResume(USER_ID, 1L);
    }

    @Test
    void switchVersionSameVersionOnlySyncsSnapshotAndRejectsMissing() {
        ResumeVersionEntity current = version(50L, 1L, "v1", "[]", true);
        when(resumeMapper.findActiveVersion(USER_ID, 50L)).thenReturn(current);
        when(resumeMapper.lockResume(USER_ID, 1L)).thenReturn(1L);
        when(resumeMapper.findDefaultVersion(USER_ID, 1L)).thenReturn(current);
        when(resumeMapper.listItems(USER_ID, 1L)).thenReturn(List.of(item(101L, 1L)));
        when(resumeMapper.updateVersionSnapshot(eq(USER_ID), eq(50L), anyString())).thenReturn(1);
        when(resumeMapper.findVersion(USER_ID, 50L)).thenReturn(current);

        ResumeVersionVO result = service.switchVersion(50L);

        assertEquals("50", result.id());
        verify(resumeMapper, never()).softDeleteItemsByResume(anyLong(), anyLong());
        verify(resumeMapper, never()).markVersionDefault(anyLong(), anyLong(), anyLong());

        when(resumeMapper.findActiveVersion(USER_ID, 99L)).thenReturn(null);
        assertThrows(BizException.class, () -> service.switchVersion(99L));

        when(resumeMapper.findActiveVersion(USER_ID, 51L)).thenReturn(version(51L, 1L, "v2", "[]", false));
        when(resumeMapper.lockResume(USER_ID, 1L)).thenReturn(null);
        assertThrows(BizException.class, () -> service.switchVersion(51L));
    }

    @Test
    void switchVersionRejectsMarkDefaultAndCurrentFailure() {
        ResumeVersionEntity target = version(50L, 1L, "v2", "[]", false);
        when(resumeMapper.findActiveVersion(USER_ID, 50L)).thenReturn(target);
        when(resumeMapper.lockResume(USER_ID, 1L)).thenReturn(1L);
        when(resumeMapper.findDefaultVersion(USER_ID, 1L))
                .thenReturn(version(40L, 1L, "v1", "[]", true));
        when(resumeMapper.listItems(USER_ID, 1L)).thenReturn(List.of());
        when(resumeMapper.markVersionDefault(USER_ID, 1L, 50L)).thenReturn(0);
        assertThrows(BizException.class, () -> service.switchVersion(50L));

        when(resumeMapper.markVersionDefault(USER_ID, 1L, 50L)).thenReturn(1);
        when(resumeMapper.markCurrentResume(USER_ID, 1L)).thenReturn(0);
        assertThrows(BizException.class, () -> service.switchVersion(50L));
    }

    @Test
    void overwriteVersionRejectsMissingLockAndUpdateFailure() {
        when(resumeMapper.findActiveVersion(USER_ID, 79L)).thenReturn(null);
        assertThrows(BizException.class, () -> service.overwriteVersionSnapshot(79L, "[]"));

        ResumeVersionEntity target = version(79L, 1L, "custom", "[]", false);
        when(resumeMapper.findActiveVersion(USER_ID, 79L)).thenReturn(target);
        when(resumeMapper.lockResume(USER_ID, 1L)).thenReturn(null);
        assertThrows(BizException.class, () -> service.overwriteVersionSnapshot(79L, "[]"));

        when(resumeMapper.lockResume(USER_ID, 1L)).thenReturn(1L);
        when(resumeMapper.updateVersionSnapshot(USER_ID, 79L, "[]")).thenReturn(0);
        assertThrows(BizException.class, () -> service.overwriteVersionSnapshot(79L, "[]"));
    }

    @Test
    void createVersionCopiesCurrentItemsAndUpdatesCurrentSnapshot() {
        ResumeEntity current = resume(1L, "主简历", true);
        ResumeVersionEntity active = version(40L, 1L, "v1", "[]", true);
        when(resumeMapper.findCurrentResume(USER_ID)).thenReturn(current);
        when(resumeMapper.lockResume(USER_ID, 1L)).thenReturn(1L);
        when(resumeMapper.countVersions(USER_ID, 1L)).thenReturn(1);
        when(resumeMapper.listItems(USER_ID, 1L)).thenReturn(List.of(item(101L, 1L)));
        when(resumeMapper.findDefaultVersion(USER_ID, 1L)).thenReturn(active);
        when(resumeMapper.updateVersionSnapshot(eq(USER_ID), eq(40L), anyString())).thenReturn(1);
        when(resumeMapper.listVersionNames(USER_ID, 1L)).thenReturn(List.of("v1"));
        when(resumeMapper.insertVersion(any(ResumeVersionEntity.class))).thenAnswer(invocation -> {
            ResumeVersionEntity version = invocation.getArgument(0);
            version.id = 600L;
            return 1;
        });

        ResumeVersionVO result = service.createVersion();

        assertEquals("600", result.id());
        assertEquals("v2", result.name());
        assertTrue(result.isDefault());
        assertEquals(1, result.itemCount());
        verify(resumeMapper).clearDefault(USER_ID, 1L);
        verify(resumeMapper).touchResume(USER_ID, 1L);
    }

    @Test
    void createVersionRejectsMissingLockAndExhaustedNames() {
        when(resumeMapper.findCurrentResume(USER_ID)).thenReturn(resume(1L, "主简历", true));
        when(resumeMapper.lockResume(USER_ID, 1L)).thenReturn(null);
        assertThrows(BizException.class, () -> service.createVersion());

        when(resumeMapper.lockResume(USER_ID, 1L)).thenReturn(1L);
        when(resumeMapper.countVersions(USER_ID, 1L)).thenReturn(0);
        when(resumeMapper.listItems(USER_ID, 1L)).thenReturn(List.of());
        when(resumeMapper.findDefaultVersion(USER_ID, 1L)).thenReturn(null);
        when(resumeMapper.listVersionNames(USER_ID, 1L)).thenReturn(List.of("v1", "v2", "v3"));
        assertThrows(BizException.class, () -> service.createVersion());
        verify(resumeMapper, never()).insertVersion(any());
    }

    @Test
    void deleteVersionRejectsMissingAndArchiveFailure() {
        when(resumeMapper.findVersion(USER_ID, 50L)).thenReturn(null);
        assertThrows(BizException.class, () -> service.deleteVersion(50L));

        ResumeVersionEntity historical = version(51L, 1L, "v2", "[]", false);
        when(resumeMapper.findVersion(USER_ID, 51L)).thenReturn(historical);
        when(resumeMapper.archiveVersion(USER_ID, 51L)).thenReturn(0);
        assertThrows(BizException.class, () -> service.deleteVersion(51L));
        verify(resumeMapper, never()).touchResume(anyLong(), anyLong());
    }

    @Test
    void ensureMatchVersionReturnsDefaultReusesLatestOrDefaultCreatesNew() {
        ResumeEntity current = resume(1L, "主简历", true);
        ResumeVersionEntity defaultVersion = version(50L, 1L, "v1", "[]", true);
        when(resumeMapper.findCurrentResume(USER_ID)).thenReturn(current);
        when(resumeMapper.findDefaultVersion(USER_ID, 1L)).thenReturn(defaultVersion);

        assertSame(defaultVersion, service.ensureMatchVersion(USER_ID));
        verify(resumeMapper, never()).listVersions(USER_ID, 1L);

        ResumeVersionEntity latest = version(51L, 1L, "v2", "[]", false);
        when(resumeMapper.findDefaultVersion(USER_ID, 1L)).thenReturn(null);
        when(resumeMapper.listVersions(USER_ID, 1L)).thenReturn(List.of(latest, defaultVersion));
        when(resumeMapper.findVersion(USER_ID, 51L)).thenReturn(latest);

        assertSame(latest, service.ensureMatchVersion(USER_ID));
        verify(resumeMapper).clearDefault(USER_ID, 1L);
        verify(resumeMapper).markVersionDefault(USER_ID, 1L, 51L);

        when(resumeMapper.listVersions(USER_ID, 1L)).thenReturn(List.of());
        when(resumeMapper.lockResume(USER_ID, 1L)).thenReturn(1L);
        when(resumeMapper.listItems(USER_ID, 1L)).thenReturn(List.of());
        when(resumeMapper.listVersionNames(USER_ID, 1L)).thenReturn(List.of());
        when(resumeMapper.insertVersion(any(ResumeVersionEntity.class))).thenAnswer(invocation -> {
            ResumeVersionEntity version = invocation.getArgument(0);
            version.id = 600L;
            return 1;
        });

        ResumeVersionEntity created = service.ensureMatchVersion(USER_ID);
        assertEquals(600L, created.id);
        assertEquals("v1", created.name);
        assertTrue(created.isDefault);
    }

    @Test
    void ensureMatchVersionRejectsExhaustedVersionNames() {
        when(resumeMapper.findCurrentResume(USER_ID)).thenReturn(resume(1L, "主简历", true));
        when(resumeMapper.findDefaultVersion(USER_ID, 1L)).thenReturn(null);
        when(resumeMapper.listVersions(USER_ID, 1L)).thenReturn(List.of());
        when(resumeMapper.lockResume(USER_ID, 1L)).thenReturn(1L);
        when(resumeMapper.listItems(USER_ID, 1L)).thenReturn(List.of());
        when(resumeMapper.listVersionNames(USER_ID, 1L)).thenReturn(List.of("v1", "v2", "v3"));

        assertThrows(BizException.class, () -> service.ensureMatchVersion(USER_ID));
        verify(resumeMapper, never()).insertVersion(any());
    }

    @Test
    void itemMappingFallsBackForMalformedTags() {
        ResumeEntity current = resume(1L, "主简历", true);
        ResumeVersionEntity defaultVersion = version(50L, 1L, "v1", "[]", true);
        ResumeItemEntity malformed = item(101L, 1L);
        malformed.skillTags = "not-json";
        malformed.rawTags = "[]";
        when(resumeMapper.findCurrentResume(USER_ID)).thenReturn(current);
        when(resumeMapper.listItems(USER_ID, 1L)).thenReturn(List.of(malformed));
        when(resumeMapper.findDefaultVersion(USER_ID, 1L)).thenReturn(defaultVersion);
        when(resumeMapper.listVersions(USER_ID, 1L)).thenReturn(List.of());
        when(resumeMapper.countVersions(USER_ID, 1L)).thenReturn(1);
        when(resumeMapper.listResumeSummaries(USER_ID)).thenReturn(List.of());

        ResumeResponse response = service.overview();

        assertEquals(List.of(), response.items().get(0).skillTags());
        assertEquals(List.of(), response.items().get(0).rawTags());
    }

    private void stubSyncActive(long resumeId, long versionId) {
        ResumeVersionEntity active = version(versionId, resumeId, "v1", "[]", true);
        when(resumeMapper.lockResume(USER_ID, resumeId)).thenReturn(resumeId);
        when(resumeMapper.listItems(USER_ID, resumeId)).thenReturn(List.of());
        when(resumeMapper.findDefaultVersion(USER_ID, resumeId)).thenReturn(active);
        when(resumeMapper.updateVersionSnapshot(eq(USER_ID), eq(versionId), anyString())).thenReturn(1);
        when(resumeMapper.findVersion(USER_ID, versionId)).thenReturn(active);
    }

    private static ResumeEntity resume(long id, String name, boolean isCurrent) {
        ResumeEntity resume = new ResumeEntity();
        resume.id = id;
        resume.userId = USER_ID;
        resume.name = name;
        resume.isCurrent = isCurrent;
        resume.updatedAt = LocalDateTime.of(2026, 12, 10, 2, 0);
        return resume;
    }

    private static ResumeVersionEntity version(long id, long resumeId, String name, String snapshot,
            boolean isDefault) {
        ResumeVersionEntity version = new ResumeVersionEntity();
        version.id = id;
        version.userId = USER_ID;
        version.resumeId = resumeId;
        version.name = name;
        version.itemSnapshot = snapshot;
        version.isDefault = isDefault;
        version.createdAt = LocalDateTime.of(2026, 12, 10, 2, 0);
        return version;
    }

    private static ResumeItemEntity item(long id, long resumeId) {
        ResumeItemEntity item = new ResumeItemEntity();
        item.id = id;
        item.userId = USER_ID;
        item.resumeId = resumeId;
        item.category = "PROJECT";
        item.title = "项目";
        item.content = "内容";
        item.skillTags = "[\"Java\"]";
        item.rawTags = "[\"Java\"]";
        item.version = 1;
        item.updatedAt = LocalDateTime.of(2026, 12, 15, 2, 0);
        return item;
    }
}
