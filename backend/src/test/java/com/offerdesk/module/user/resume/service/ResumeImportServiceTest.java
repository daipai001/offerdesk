package com.offerdesk.module.user.resume.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.offerdesk.common.ai.AiClient;
import com.offerdesk.common.api.BizException;
import com.offerdesk.common.ratelimit.RateLimitService;
import com.offerdesk.common.storage.FileStorage;
import com.offerdesk.common.storage.StorageException;
import com.offerdesk.common.web.RequestContext;
import com.offerdesk.module.user.account.domain.entity.UserEntity;
import com.offerdesk.module.user.account.mapper.UserMapper;
import com.offerdesk.module.user.account.service.AccountWriteGuard;
import com.offerdesk.module.user.account.service.DesensitizeService;
import com.offerdesk.module.user.ai.service.AiGate;
import com.offerdesk.module.user.ai.service.AiUsageService;
import com.offerdesk.module.user.resume.domain.dto.ResumeImportConfirmRequest;
import com.offerdesk.module.user.resume.domain.dto.ResumeImportItem;
import com.offerdesk.module.user.resume.domain.entity.ResumeEntity;
import com.offerdesk.module.user.resume.domain.entity.ResumeImportEntity;
import com.offerdesk.module.user.resume.domain.entity.ResumeVersionEntity;
import com.offerdesk.module.user.resume.domain.vo.ResumeImportConfirmResponse;
import com.offerdesk.module.user.resume.domain.vo.ResumeImportVO;
import com.offerdesk.module.user.resume.mapper.ResumeImportMapper;
import com.offerdesk.module.user.resume.service.impl.ResumeImportServiceImpl;
import com.offerdesk.module.user.resume.support.ResumeFileTextExtractor;
import com.offerdesk.module.user.resume.support.ResumeTextParser;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.mock.web.MockMultipartFile;

@ExtendWith(MockitoExtension.class)
class ResumeImportServiceTest {

    @Mock
    private ResumeImportMapper importMapper;
    @Mock
    private UserMapper userMapper;
    @Mock
    private ResumeService resumeService;
    @Mock
    private ResumeFileTextExtractor textExtractor;
    @Mock
    private ResumeTextParser textParser;
    @Mock
    private AiResumeParseService aiResumeParseService;
    @Mock
    private AiGate aiGate;
    @Mock
    private AiUsageService aiUsageService;
    @Mock
    private DesensitizeService desensitizeService;
    @Mock
    private RateLimitService rateLimitService;
    @Mock
    private FileStorage resumeStorage;
    @Mock
    private AccountWriteGuard accountWriteGuard;

    private ResumeImportServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new ResumeImportServiceImpl(importMapper, userMapper, resumeService,
                textExtractor, textParser, aiResumeParseService, aiGate, aiUsageService,
                desensitizeService, new ObjectMapper(), rateLimitService, resumeStorage,
                accountWriteGuard);
        RequestContext.setUserId(9L);
    }

    @AfterEach
    void tearDown() {
        RequestContext.clear();
    }

    @Test
    void uploadRejectsInvalidFiles() {
        assertThrows(BizException.class, () -> service.upload(null));

        MultipartFile empty = mock(MultipartFile.class);
        when(empty.isEmpty()).thenReturn(true);
        assertThrows(BizException.class, () -> service.upload(empty));

        MultipartFile huge = mock(MultipartFile.class);
        when(huge.isEmpty()).thenReturn(false);
        when(huge.getSize()).thenReturn(10L * 1024 * 1024 + 1);
        assertThrows(BizException.class, () -> service.upload(huge));

        MultipartFile wrongType = new MockMultipartFile("file", "resume.exe",
                "application/octet-stream", "data".getBytes(StandardCharsets.UTF_8));
        assertThrows(BizException.class, () -> service.upload(wrongType));
    }

    @Test
    void uploadRejectsUnreadableEmptyOrExtractionFailures() throws Exception {
        MultipartFile unreadable = mock(MultipartFile.class);
        when(unreadable.isEmpty()).thenReturn(false);
        when(unreadable.getSize()).thenReturn(10L);
        when(unreadable.getOriginalFilename()).thenReturn("resume.txt");
        when(unreadable.getBytes()).thenThrow(new IOException("read failed"));
        assertThrows(BizException.class, () -> service.upload(unreadable));

        byte[] bytes = "resume text".getBytes(StandardCharsets.UTF_8);
        MultipartFile file = new MockMultipartFile("file", "resume.txt", "text/plain", bytes);
        when(textExtractor.extract(any(byte[].class), eq("txt")))
                .thenThrow(new IOException("parse failed"));
        assertThrows(BizException.class, () -> service.upload(file));

        when(textExtractor.extract(any(byte[].class), eq("txt"))).thenReturn("  ");
        assertThrows(BizException.class, () -> service.upload(file));

        when(textExtractor.extract(any(byte[].class), eq("txt"))).thenReturn("raw text");
        when(desensitizeService.maskForUser(9L, "raw text")).thenReturn("masked");
        when(aiGate.textAvailable(9L)).thenReturn(false);
        when(textParser.parse("masked")).thenReturn(List.of());
        when(aiResumeParseService.consolidateForImport(List.of())).thenReturn(List.of());
        assertThrows(BizException.class, () -> service.upload(file));
    }

    @Test
    void uploadUsesRuleFallbackAndInsertsReviewRecord() throws Exception {
        MultipartFile file = new MockMultipartFile("file", "folder/我的简历.md",
                "text/markdown", "raw resume text".getBytes(StandardCharsets.UTF_8));
        List<ResumeImportItem> parsed = List.of(
                new ResumeImportItem("PROJECT", "OfferDesk", "Java backend", "QPS 200", List.of("Java")),
                new ResumeImportItem("SKILL", "技能", "Java、SQL", null, List.of("Java", "SQL")));
        UserEntity user = new UserEntity();
        user.id = 9L;
        user.agreementVersion = "v2";
        ResumeEntity resume = resume(5L, "我的简历", null);
        when(textExtractor.extract(any(byte[].class), eq("md"))).thenReturn("raw resume text");
        when(desensitizeService.maskForUser(9L, "raw resume text")).thenReturn("masked resume");
        when(aiGate.textAvailable(9L)).thenReturn(false);
        when(textParser.parse("masked resume")).thenReturn(parsed);
        when(aiResumeParseService.consolidateForImport(anyList()))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(resumeStorage.put(anyString(), any(InputStream.class), anyLong(), nullable(String.class)))
                .thenReturn("stored");
        when(userMapper.findById(9L)).thenReturn(user);
        when(resumeService.currentResume(9L)).thenReturn(resume);
        doAnswer(invocation -> {
            ResumeImportEntity entity = invocation.getArgument(0);
            entity.id = 11L;
            return 1;
        }).when(importMapper).insert(any(ResumeImportEntity.class));

        ResumeImportVO vo = service.upload(file);

        assertEquals("11", vo.importId());
        assertEquals("REVIEW_REQUIRED", vo.status());
        assertEquals("我的简历.md", vo.originalName());
        assertEquals("5", vo.resumeId());
        assertEquals("我的简历", vo.resumeName());
        assertFalse(vo.resumeDeleted());
        assertEquals(2, vo.items().size());
        assertEquals("RULE", vo.parseEngine());
        assertNotNull(vo.expiresAt());
        verify(rateLimitService).checkUserStrict("resume-import", 9L, 10, Duration.ofHours(1));
        verify(accountWriteGuard).requireWritable(9L);
        ArgumentCaptor<ResumeImportEntity> saved = ArgumentCaptor.forClass(ResumeImportEntity.class);
        verify(importMapper).insert(saved.capture());
        ResumeImportEntity entity = saved.getValue();
        assertEquals(9L, entity.userId);
        assertEquals(5L, entity.resumeId);
        assertEquals("我的简历.md", entity.originalName);
        assertEquals("text/markdown", entity.mimeType);
        assertEquals("v2", entity.agreementVersion);
        assertEquals("REVIEW_REQUIRED", entity.status);
        assertEquals(100, entity.progress);
        assertEquals(64, entity.checksum.length());
        assertTrue(entity.storageKey.startsWith("9/"));
        assertTrue(entity.storageKey.endsWith(".md"));
        assertTrue(entity.parsedSnapshot.contains("OfferDesk"));
        assertTrue(entity.expiresAt.isAfter(LocalDateTime.now(ZoneOffset.UTC)));
    }

    @Test
    void uploadUsesAiParsingAndFallsBackToDefaults() throws Exception {
        byte[] bytes = "raw resume text".getBytes(StandardCharsets.UTF_8);
        MultipartFile file = new MockMultipartFile("file", "", null, bytes);
        List<ResumeImportItem> aiItems = List.of(
                new ResumeImportItem("PROJECT", "OfferDesk", "Backend", "200 QPS", List.of("Java")));
        AiClient.AiCompletion usage = new AiClient.AiCompletion("{}", 100, 50, 200);
        when(textExtractor.extract(any(byte[].class), eq("txt"))).thenReturn("raw");
        when(desensitizeService.maskForUser(9L, "raw")).thenReturn("masked");
        when(aiGate.textAvailable(9L)).thenReturn(true);
        when(aiResumeParseService.parse("masked"))
                .thenReturn(new AiResumeParseService.Result(aiItems, usage));
        when(aiResumeParseService.model()).thenReturn("deepseek-chat");
        when(aiResumeParseService.consolidateForImport(aiItems)).thenReturn(aiItems);
        when(resumeStorage.put(anyString(), any(InputStream.class), anyLong(), nullable(String.class)))
                .thenReturn("stored");
        when(userMapper.findById(9L)).thenReturn(null);
        when(resumeService.currentResume(9L)).thenReturn(resume(5L, "默认简历", null));
        doAnswer(invocation -> {
            ResumeImportEntity entity = invocation.getArgument(0);
            entity.id = 12L;
            return 1;
        }).when(importMapper).insert(any(ResumeImportEntity.class));

        ResumeImportVO vo = service.upload(file);

        assertEquals("resume.txt", vo.originalName());
        assertEquals("AI", vo.parseEngine());
        verify(aiUsageService).record(eq(9L), eq("RESUME_IMP"), eq(0L), eq("deepseek-chat"),
                eq(usage), eq(true), isNull());
        ArgumentCaptor<ResumeImportEntity> saved = ArgumentCaptor.forClass(ResumeImportEntity.class);
        verify(importMapper).insert(saved.capture());
        assertEquals("application/octet-stream", saved.getValue().mimeType);
        assertEquals("prd-2026-11", saved.getValue().agreementVersion);
        assertEquals("AI", saved.getValue().parseEngine);
    }

    @Test
    void uploadFallsBackToRulesWhenAiThrowsOrReturnsNoItems() throws Exception {
        byte[] bytes = "raw resume text".getBytes(StandardCharsets.UTF_8);
        MultipartFile file = new MockMultipartFile("file", "resume.txt", "text/plain", bytes);
        ResumeImportItem ruleItem = new ResumeImportItem("SKILL", "技能", "Java", null, List.of("Java"));
        when(textExtractor.extract(any(byte[].class), eq("txt"))).thenReturn("raw");
        when(desensitizeService.maskForUser(9L, "raw")).thenReturn("masked");
        when(aiGate.textAvailable(9L)).thenReturn(true);
        when(aiResumeParseService.model()).thenReturn("deepseek-chat");
        when(aiResumeParseService.parse("masked")).thenThrow(new IllegalStateException("model down"));
        when(textParser.parse("masked")).thenReturn(List.of(ruleItem));
        when(aiResumeParseService.consolidateForImport(List.of(ruleItem))).thenReturn(List.of(ruleItem));
        when(resumeStorage.put(anyString(), any(InputStream.class), anyLong(), nullable(String.class)))
                .thenReturn("stored");
        when(resumeService.currentResume(9L)).thenReturn(resume(5L, "简历", null));
        doAnswer(invocation -> {
            ResumeImportEntity entity = invocation.getArgument(0);
            entity.id = 13L;
            return 1;
        }).when(importMapper).insert(any(ResumeImportEntity.class));

        ResumeImportVO first = service.upload(file);

        assertEquals("RULE", first.parseEngine());
        verify(aiUsageService).recordFailure(eq(9L), eq("RESUME_IMP"), eq(0L),
                eq("deepseek-chat"), anyLong(), eq("IllegalStateException"));

        doReturn(new AiResumeParseService.Result(List.of(),
                new AiClient.AiCompletion("{}", 10, 5, 100)))
                .when(aiResumeParseService).parse("masked");

        ResumeImportVO second = service.upload(file);

        assertEquals("RULE", second.parseEngine());
        verify(aiUsageService).record(eq(9L), eq("RESUME_IMP"), eq(0L), eq("deepseek-chat"),
                any(AiClient.AiCompletion.class), eq(true), isNull());
    }

    @Test
    void uploadCleansUpFileWhenInsertOrStorageFails() throws Exception {
        byte[] bytes = "raw resume text".getBytes(StandardCharsets.UTF_8);
        MultipartFile file = new MockMultipartFile("file", "resume.txt", "text/plain", bytes);
        List<ResumeImportItem> items = List.of(
                new ResumeImportItem("SKILL", "技能", "Java", null, List.of("Java")));
        when(textExtractor.extract(any(byte[].class), eq("txt"))).thenReturn("raw");
        when(desensitizeService.maskForUser(9L, "raw")).thenReturn("masked");
        when(aiGate.textAvailable(9L)).thenReturn(false);
        when(textParser.parse("masked")).thenReturn(items);
        when(aiResumeParseService.consolidateForImport(items)).thenReturn(items);
        when(resumeService.currentResume(9L)).thenReturn(resume(5L, "简历", null));
        when(resumeStorage.put(anyString(), any(InputStream.class), anyLong(), nullable(String.class)))
                .thenThrow(new StorageException("oss down"));
        assertThrows(BizException.class, () -> service.upload(file));

        when(resumeStorage.put(anyString(), any(InputStream.class), anyLong(), nullable(String.class)))
                .thenReturn("stored");
        when(importMapper.insert(any(ResumeImportEntity.class)))
                .thenThrow(new RuntimeException("db down"));
        assertThrows(RuntimeException.class, () -> service.upload(file));
        verify(resumeStorage).delete(anyString());
    }

    @Test
    void uploadHandlesInputStreamFailure() throws Exception {
        byte[] bytes = "raw resume text".getBytes(StandardCharsets.UTF_8);
        MultipartFile file = mock(MultipartFile.class);
        when(file.isEmpty()).thenReturn(false);
        when(file.getSize()).thenReturn((long) bytes.length);
        when(file.getOriginalFilename()).thenReturn("resume.txt");
        when(file.getBytes()).thenReturn(bytes);
        when(file.getInputStream()).thenThrow(new IOException("stream failed"));
        when(textExtractor.extract(any(byte[].class), eq("txt"))).thenReturn("raw");
        when(desensitizeService.maskForUser(9L, "raw")).thenReturn("masked");
        when(aiGate.textAvailable(9L)).thenReturn(false);
        List<ResumeImportItem> items = List.of(
                new ResumeImportItem("SKILL", "技能", "Java", null, List.of("Java")));
        when(textParser.parse("masked")).thenReturn(items);
        when(aiResumeParseService.consolidateForImport(items)).thenReturn(items);

        assertThrows(BizException.class, () -> service.upload(file));
    }

    @Test
    void detailRejectsMissingExpiredAndReturnsSnapshot() {
        when(importMapper.findById(9L, 11L)).thenReturn(null);
        assertThrows(BizException.class, () -> service.detail(11L));

        ResumeImportEntity expired = entity(12L, "REVIEW_REQUIRED", "CURRENT");
        expired.expiresAt = LocalDateTime.now(ZoneOffset.UTC).minusDays(1);
        when(importMapper.findById(9L, 12L)).thenReturn(expired);
        assertThrows(BizException.class, () -> service.detail(12L));

        ResumeImportEntity withResume = entity(13L, "REVIEW_REQUIRED", "CURRENT");
        withResume.resumeId = 5L;
        withResume.parseEngine = null;
        withResume.parsedSnapshot = "{\"items\":[{\"category\":\"SKILL\",\"title\":\"技能\","
                + "\"content\":\"Java\",\"metrics\":null,\"skillTags\":[\"Java\"]}]}";
        ResumeEntity deleted = resume(5L, "旧简历", LocalDateTime.of(2026, 12, 1, 0, 0));
        when(importMapper.findById(9L, 13L)).thenReturn(withResume);
        when(resumeService.findResumeIncludingDeleted(9L, 5L)).thenReturn(deleted);

        ResumeImportVO vo = service.detail(13L);

        assertEquals("13", vo.importId());
        assertEquals("5", vo.resumeId());
        assertTrue(vo.resumeDeleted());
        assertEquals("RULE", vo.parseEngine());
        assertEquals(1, vo.items().size());
        assertEquals("Java", vo.items().get(0).content());

        ResumeImportEntity noResume = entity(14L, "REVIEW_REQUIRED", "CURRENT");
        noResume.resumeId = null;
        noResume.parsedSnapshot = "not-json";
        when(importMapper.findById(9L, 14L)).thenReturn(noResume);
        when(resumeService.currentResume(9L)).thenReturn(null);

        ResumeImportVO empty = service.detail(14L);

        assertNull(empty.resumeId());
        assertNull(empty.resumeName());
        assertFalse(empty.resumeDeleted());
        assertTrue(empty.items().isEmpty());
    }

    @Test
    void confirmValidatesStateExpiryAndItems() {
        when(importMapper.findById(9L, 11L)).thenReturn(entity(11L, "CONFIRMED", "CURRENT"));
        assertThrows(BizException.class,
                () -> service.confirm(11L, new ResumeImportConfirmRequest(null)));

        when(importMapper.findById(9L, 12L)).thenReturn(entity(12L, "FAILED", "CURRENT"));
        assertThrows(BizException.class,
                () -> service.confirm(12L, new ResumeImportConfirmRequest(null)));

        ResumeImportEntity expired = entity(13L, "REVIEW_REQUIRED", "CURRENT");
        expired.expiresAt = LocalDateTime.now(ZoneOffset.UTC).minusDays(1);
        when(importMapper.findById(9L, 13L)).thenReturn(expired);
        assertThrows(BizException.class,
                () -> service.confirm(13L, new ResumeImportConfirmRequest(null)));

        ResumeImportEntity empty = entity(14L, "REVIEW_REQUIRED", "CURRENT");
        empty.parsedSnapshot = "{\"items\":[]}";
        when(importMapper.findById(9L, 14L)).thenReturn(empty);
        assertThrows(BizException.class,
                () -> service.confirm(14L, new ResumeImportConfirmRequest(List.of())));
    }

    @Test
    void confirmImportsItemsAndCleansUpStorage() {
        ResumeImportEntity entity = entity(11L, "REVIEW_REQUIRED", "STORED");
        entity.resumeId = null;
        when(importMapper.findById(9L, 11L)).thenReturn(entity);
        when(resumeService.currentResume(9L)).thenReturn(resume(5L, "简历", null));
        List<ResumeImportItem> items = List.of(
                new ResumeImportItem("SKILL", "技能", "Java", null, List.of("Java")),
                new ResumeImportItem("SKILL", "空条目", " ", null, List.of()));
        ResumeVersionEntity version = new ResumeVersionEntity();
        version.id = 21L;
        when(resumeService.importItems(9L, 5L, items)).thenReturn(version);
        when(importMapper.confirm(eq(9L), eq(11L), eq(21L), any(LocalDateTime.class))).thenReturn(1);

        ResumeImportConfirmResponse response =
                service.confirm(11L, new ResumeImportConfirmRequest(items));

        assertEquals("11", response.importId());
        assertEquals("CONFIRMED", response.status());
        assertEquals("21", response.versionId());
        assertEquals(1, response.itemCount());
        verify(resumeStorage).delete("STORED");
        verify(importMapper).clearConfirmedFile(11L);
    }

    @Test
    void confirmUsesSnapshotAndRejectsConcurrentConfirmation() {
        ResumeImportEntity entity = entity(12L, "REVIEW_REQUIRED", "STORED");
        entity.resumeId = 5L;
        entity.parsedSnapshot = "{\"items\":[{\"category\":\"PROJECT\",\"title\":\"OfferDesk\","
                + "\"content\":\"Java\",\"metrics\":null,\"skillTags\":[]}]}";
        when(importMapper.findById(9L, 12L)).thenReturn(entity);
        ResumeVersionEntity version = new ResumeVersionEntity();
        version.id = 22L;
        when(resumeService.importItems(eq(9L), eq(5L), anyList())).thenReturn(version);
        when(importMapper.confirm(eq(9L), eq(12L), eq(22L), any(LocalDateTime.class))).thenReturn(0);

        assertThrows(BizException.class, () -> service.confirm(12L, null));
        verify(resumeStorage, never()).delete(anyString());
        verify(importMapper, never()).clearConfirmedFile(12L);
    }

    @Test
    void confirmIgnoresCleanupFailure() {
        ResumeImportEntity entity = entity(13L, "REVIEW_REQUIRED", "STORED");
        entity.resumeId = 5L;
        entity.parsedSnapshot = "{\"items\":[{\"category\":\"PROJECT\",\"title\":\"OfferDesk\","
                + "\"content\":\"Java\",\"metrics\":null,\"skillTags\":[]}]}";
        when(importMapper.findById(9L, 13L)).thenReturn(entity);
        ResumeVersionEntity version = new ResumeVersionEntity();
        version.id = 23L;
        when(resumeService.importItems(eq(9L), eq(5L), anyList())).thenReturn(version);
        when(importMapper.confirm(eq(9L), eq(13L), eq(23L), any(LocalDateTime.class))).thenReturn(1);
        doThrow(new StorageException("delete down")).when(resumeStorage).delete("STORED");

        ResumeImportConfirmResponse response = service.confirm(13L, null);

        assertEquals("CONFIRMED", response.status());
        verify(importMapper, never()).clearConfirmedFile(13L);
    }

    private static ResumeEntity resume(long id, String name, LocalDateTime deletedAt) {
        ResumeEntity resume = new ResumeEntity();
        resume.id = id;
        resume.userId = 9L;
        resume.name = name;
        resume.deletedAt = deletedAt;
        return resume;
    }

    private static ResumeImportEntity entity(long id, String status, String storageKey) {
        ResumeImportEntity entity = new ResumeImportEntity();
        entity.id = id;
        entity.userId = 9L;
        entity.resumeId = 5L;
        entity.originalName = "resume.pdf";
        entity.storageKey = storageKey;
        entity.status = status;
        entity.parseEngine = "RULE";
        entity.parsedSnapshot = "{\"items\":[]}";
        entity.expiresAt = LocalDateTime.now(ZoneOffset.UTC).plusDays(7);
        return entity;
    }
}
