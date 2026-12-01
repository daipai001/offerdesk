package com.offerdesk.module.user.resume.service.impl;

import com.offerdesk.module.user.resume.service.ResumeImportService;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.offerdesk.common.api.BizException;
import com.offerdesk.common.api.ErrorCode;
import com.offerdesk.common.ratelimit.RateLimitService;
import com.offerdesk.common.storage.FileStorage;
import com.offerdesk.common.storage.StorageException;
import com.offerdesk.common.web.RequestContext;
import com.offerdesk.module.user.resume.domain.dto.ResumeImportConfirmRequest;
import com.offerdesk.module.user.resume.domain.dto.ResumeImportItem;
import com.offerdesk.module.user.resume.domain.entity.ResumeEntity;
import com.offerdesk.module.user.resume.domain.entity.ResumeImportEntity;
import com.offerdesk.module.user.resume.domain.entity.ResumeVersionEntity;
import com.offerdesk.module.user.account.domain.entity.UserEntity;
import com.offerdesk.module.user.resume.mapper.ResumeImportMapper;
import com.offerdesk.module.user.account.mapper.UserMapper;
import com.offerdesk.module.user.ai.service.AiGate;
import com.offerdesk.module.user.ai.service.AiUsageService;
import com.offerdesk.module.user.resume.support.ResumeFileTextExtractor;
import com.offerdesk.module.user.resume.support.ResumeTextParser;
import com.offerdesk.module.user.resume.domain.vo.ResumeImportConfirmResponse;
import com.offerdesk.module.user.resume.domain.vo.ResumeImportVO;
import java.io.InputStream;
import java.io.IOException;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import com.offerdesk.module.user.account.service.DesensitizeService;
import com.offerdesk.module.user.account.service.AccountWriteGuard;
import com.offerdesk.module.user.resume.service.AiResumeParseService;
import com.offerdesk.module.user.resume.service.ResumeService;

import com.offerdesk.common.util.AfterCommit;
import com.offerdesk.common.util.UserTime;
/**
 * 简历导入：上传 PDF/DOCX/TXT → 提取文本 → 脱敏 → AI 归类为四类能力条目（失败回退规则解析）。
 * 用户确认后才写入能力库并生成新的简历版本快照。
 */
@Service
public class ResumeImportServiceImpl implements ResumeImportService {

    private static final Logger log = LoggerFactory.getLogger(ResumeImportService.class);
    private static final Set<String> ALLOWED_EXTENSIONS = Set.of("pdf", "docx", "txt", "md");
    private static final long MAX_FILE_SIZE = 10L * 1024 * 1024;
    private static final int EXPIRE_DAYS = 7;
    private static final String DEFAULT_AGREEMENT = "prd-2026-11";

    private final ResumeImportMapper importMapper;
    private final UserMapper userMapper;
    private final ResumeService resumeService;
    private final ResumeFileTextExtractor textExtractor;
    private final ResumeTextParser textParser;
    private final AiResumeParseService aiResumeParseService;
    private final AiGate aiGate;
    private final AiUsageService aiUsageService;
    private final DesensitizeService desensitizeService;
    private final ObjectMapper objectMapper;
    private final RateLimitService rateLimitService;
    private final FileStorage resumeStorage;
    private final AccountWriteGuard accountWriteGuard;

    public ResumeImportServiceImpl(ResumeImportMapper importMapper, UserMapper userMapper,
            ResumeService resumeService, ResumeFileTextExtractor textExtractor,
            ResumeTextParser textParser, AiResumeParseService aiResumeParseService,
            AiGate aiGate, AiUsageService aiUsageService,
            DesensitizeService desensitizeService,
            ObjectMapper objectMapper, RateLimitService rateLimitService,
            @Qualifier("resumeFileStorage") FileStorage resumeStorage,
            AccountWriteGuard accountWriteGuard) {
        this.importMapper = importMapper;
        this.userMapper = userMapper;
        this.resumeService = resumeService;
        this.textExtractor = textExtractor;
        this.textParser = textParser;
        this.aiResumeParseService = aiResumeParseService;
        this.aiGate = aiGate;
        this.aiUsageService = aiUsageService;
        this.desensitizeService = desensitizeService;
        this.objectMapper = objectMapper;
        this.rateLimitService = rateLimitService;
        this.resumeStorage = resumeStorage;
        this.accountWriteGuard = accountWriteGuard;
    }

    public ResumeImportVO upload(MultipartFile file) {
        long userId = RequestContext.requireUserId();
        rateLimitService.checkUserStrict("resume-import", userId, 10, Duration.ofHours(1));
        accountWriteGuard.requireWritable(userId);
        if (file == null || file.isEmpty()) {
            throw new BizException(ErrorCode.INVALID_PARAM, "请选择简历文件");
        }
        if (file.getSize() > MAX_FILE_SIZE) {
            throw new BizException(ErrorCode.FILE_TOO_LARGE, "简历文件不能超过 10MB");
        }

        String originalName = sanitizeName(file.getOriginalFilename());
        String extension = extensionOf(originalName);
        if (!ALLOWED_EXTENSIONS.contains(extension)) {
            throw new BizException(ErrorCode.FILE_TYPE_UNSUPPORTED, "仅支持 PDF / DOCX / TXT / MD");
        }

        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException ex) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "读取文件失败");
        }

        String text;
        try {
            text = textExtractor.extract(bytes, extension);
        } catch (IOException ex) {
            throw new BizException(ErrorCode.PARSE_FAILED, "文件解析失败，请确认文件未加密或未损坏");
        }
        if (text == null || text.isBlank()) {
            throw new BizException(ErrorCode.PARSE_FAILED, "未能从文件中提取到文本");
        }

        String masked = desensitizeService.maskForUser(userId, text);
        ParseOutcome outcome = parseItems(userId, masked);
        List<ResumeImportItem> items = outcome.items();
        if (items.isEmpty()) {
            throw new BizException(ErrorCode.PARSE_FAILED, "未识别到可导入的能力条目，请手动添加");
        }

        String storageKey = userId + "/" + UUID.randomUUID() + "." + extension;
        try (InputStream input = file.getInputStream()) {
            resumeStorage.put(storageKey, input, file.getSize(), file.getContentType());
        } catch (IOException ex) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "保存简历文件失败");
        } catch (StorageException ex) {
            log.error("save resume file failed, user_id={}", userId, ex);
            throw new BizException(ErrorCode.INTERNAL_ERROR, "保存简历文件失败");
        }

        UserEntity user = userMapper.findById(userId);
        ResumeEntity targetResume = resumeService.currentResume(userId);
        ResumeImportEntity entity = new ResumeImportEntity();
        entity.userId = userId;
        entity.resumeId = targetResume.id;
        entity.originalName = originalName;
        entity.mimeType = file.getContentType() == null ? "application/octet-stream" : file.getContentType();
        entity.fileSize = file.getSize();
        entity.checksum = sha256(bytes);
        entity.storageKey = storageKey;
        entity.agreementVersion = user == null || user.agreementVersion == null
                ? DEFAULT_AGREEMENT : user.agreementVersion;
        entity.status = "REVIEW_REQUIRED";
        entity.progress = 100;
        entity.parsedSnapshot = writeItems(items);
        entity.parseEngine = outcome.engine();
        entity.expiresAt = LocalDateTime.now(ZoneOffset.UTC).plusDays(EXPIRE_DAYS);

        try {
            importMapper.insert(entity);
        } catch (RuntimeException ex) {
            deleteQuietly(storageKey);
            throw ex;
        }
        return new ResumeImportVO(Long.toString(entity.id), entity.status, originalName,
                Long.toString(targetResume.id), targetResume.name, false, items,
                outcome.engine(), UserTime.toOffset(entity.expiresAt));
    }

    public ResumeImportVO detail(long importId) {
        long userId = RequestContext.requireUserId();
        ResumeImportEntity entity = requireImport(userId, importId);
        if (entity.expiresAt != null && !entity.expiresAt.isAfter(LocalDateTime.now(ZoneOffset.UTC))) {
            throw new BizException(ErrorCode.RESOURCE_EXPIRED, "简历解析结果已过期，请重新上传");
        }
        ResumeEntity target = entity.resumeId == null
                ? resumeService.currentResume(userId)
                : resumeService.findResumeIncludingDeleted(userId, entity.resumeId);
        return new ResumeImportVO(Long.toString(entity.id), entity.status, entity.originalName,
                target == null ? null : Long.toString(target.id),
                target == null ? null : target.name,
                target != null && target.deletedAt != null,
                readItems(entity.parsedSnapshot),
                entity.parseEngine == null ? "RULE" : entity.parseEngine,
                UserTime.toOffset(entity.expiresAt));
    }

    /**
     * 确认导入：把选中的候选条目写入能力库，并生成新的简历版本。
     */
    @Transactional
    public ResumeImportConfirmResponse confirm(long importId, ResumeImportConfirmRequest request) {
        long userId = RequestContext.requireUserId();
        accountWriteGuard.requireWritable(userId);
        ResumeImportEntity entity = requireImport(userId, importId);
        if ("CONFIRMED".equals(entity.status)) {
            throw new BizException(ErrorCode.DUPLICATE_RESOURCE, "该简历已确认导入");
        }
        if (!"REVIEW_REQUIRED".equals(entity.status)) {
            throw new BizException(ErrorCode.INVALID_PARAM, "当前导入状态不可确认");
        }
        if (entity.expiresAt != null && !entity.expiresAt.isAfter(LocalDateTime.now(ZoneOffset.UTC))) {
            throw new BizException(ErrorCode.RESOURCE_EXPIRED, "简历解析结果已过期，请重新上传");
        }

        List<ResumeImportItem> items = request == null || request.items() == null || request.items().isEmpty()
                ? readItems(entity.parsedSnapshot) : request.items();
        if (items.isEmpty()) {
            throw new BizException(ErrorCode.INVALID_PARAM, "请至少选择一条要导入的能力");
        }

        long targetResumeId = entity.resumeId == null
                ? resumeService.currentResume(userId).id : entity.resumeId;
        ResumeVersionEntity version = resumeService.importItems(userId, targetResumeId, items);
        int confirmed = importMapper.confirm(userId, importId, version.id, LocalDateTime.now(ZoneOffset.UTC));
        if (confirmed == 0) {
            // 并发双击时只有一个请求能把 REVIEW_REQUIRED 改成 CONFIRMED，其余必须回滚已写入的版本/条目。
            throw new BizException(ErrorCode.DUPLICATE_RESOURCE, "该简历已确认导入");
        }
        String storageKey = entity.storageKey;
        AfterCommit.run(() -> cleanupConfirmedFile(userId, importId, storageKey));
        return new ResumeImportConfirmResponse(Long.toString(importId), "CONFIRMED",
                Long.toString(version.id),
                items.stream().filter(item -> item.content() != null && !item.content().isBlank()).toList().size());
    }

    private void cleanupConfirmedFile(long userId, long importId, String storageKey) {
        try {
            if (storageKey != null && !storageKey.isBlank()) {
                resumeStorage.delete(storageKey);
            }
            importMapper.clearConfirmedFile(importId);
        } catch (RuntimeException ex) {
            // 删除失败时保留 storage_key / parsed_snapshot，交给过期清理任务重试。
            log.warn("cleanup confirmed resume import {} failed, user_id={}: {}",
                    importId, userId, ex.getMessage());
        }
    }

    /**
     * 优先用 AI 做「项目 / 实习 / 技能 / 奖项」四类归类；
     * AI 未启用、超时或输出非法时回退到确定性规则解析，保证导入不中断。
     */
    private ParseOutcome parseItems(long userId, String masked) {
        if (aiGate.textAvailable(userId)) {
            long startedAt = System.nanoTime();
            try {
                AiResumeParseService.Result result = aiResumeParseService.parse(masked);
                aiUsageService.record(userId, "RESUME_IMP", 0,
                        aiResumeParseService.model(), result.usage(), true, null);
                if (!result.items().isEmpty()) {
                    return new ParseOutcome(aiResumeParseService.consolidateForImport(result.items()), "AI");
                }
            } catch (Exception ex) {
                long latencyMs = (System.nanoTime() - startedAt) / 1_000_000;
                aiUsageService.recordFailure(userId, "RESUME_IMP", 0,
                        aiResumeParseService.model(), latencyMs, ex.getClass().getSimpleName());
                log.warn("AI 简历解析失败，回退规则解析：{}", ex.getMessage());
            }
        }
        return new ParseOutcome(aiResumeParseService.consolidateForImport(textParser.parse(masked)), "RULE");
    }

    private record ParseOutcome(List<ResumeImportItem> items, String engine) {
    }

    private ResumeImportEntity requireImport(long userId, long importId) {
        ResumeImportEntity entity = importMapper.findById(userId, importId);
        if (entity == null) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        return entity;
    }

    private String sanitizeName(String originalName) {
        if (originalName == null || originalName.isBlank()) {
            return "resume.txt";
        }
        String name = Paths.get(originalName).getFileName().toString().trim();
        return name.length() > 255 ? name.substring(name.length() - 255) : name;
    }

    private String extensionOf(String name) {
        int dot = name.lastIndexOf('.');
        return dot < 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException ex) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "文件校验失败");
        }
    }

    private String writeItems(List<ResumeImportItem> items) {
        try {
            return objectMapper.writeValueAsString(Map.of("items", items));
        } catch (JsonProcessingException ex) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "解析结果序列化失败");
        }
    }

    private List<ResumeImportItem> readItems(String snapshot) {
        if (snapshot == null || snapshot.isBlank()) {
            return List.of();
        }
        try {
            JsonNode node = objectMapper.readTree(snapshot);
            JsonNode items = node.get("items");
            if (items == null || !items.isArray()) {
                return List.of();
            }
            return objectMapper.convertValue(items, new TypeReference<List<ResumeImportItem>>() {
            });
        } catch (Exception ex) {
            return List.of();
        }
    }

    private void deleteQuietly(String storageKey) {
        try {
            resumeStorage.delete(storageKey);
        } catch (StorageException ignored) {
            // 入库失败时尽力清理对象，不覆盖原始异常。
        }
    }

}
