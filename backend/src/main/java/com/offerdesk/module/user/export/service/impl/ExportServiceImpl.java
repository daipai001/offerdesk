package com.offerdesk.module.user.export.service.impl;

import com.offerdesk.module.user.export.service.ExportService;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.offerdesk.common.api.BizException;
import com.offerdesk.common.api.ErrorCode;
import com.offerdesk.common.csv.CsvWriter;
import com.offerdesk.common.ratelimit.RateLimitService;
import com.offerdesk.common.storage.FileStorage;
import com.offerdesk.common.storage.StorageException;
import com.offerdesk.common.web.RequestContext;
import com.offerdesk.module.user.export.domain.dto.ExportRequest;
import com.offerdesk.module.user.export.domain.entity.ExportTaskEntity;
import com.offerdesk.module.user.export.event.ExportRequestedEvent;
import com.offerdesk.module.user.export.mapper.ExportMapper;
import com.offerdesk.module.user.export.domain.vo.ExportListResponse;
import com.offerdesk.module.user.export.domain.vo.ExportTaskVO;
import java.io.BufferedWriter;
import java.io.InputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import com.offerdesk.module.user.export.domain.vo.ExportFile;
import com.offerdesk.module.user.account.service.AccountWriteGuard;

import com.offerdesk.common.util.UserTime;
/**
 * 数据导出：JSON 为完整关系型快照，CSV 为岗位与投递扁平摘要。
 * 创建任务后立即返回 RUNNING，由独立的异步线程池生成文件；前端轮询任务状态。
 */
@Service
public class ExportServiceImpl implements ExportService {

    private static final Logger log = LoggerFactory.getLogger(ExportService.class);
    private static final int TASK_LIMIT = 20;
    private static final int EXPIRES_HOURS = 24;
    private static final long MAX_EXPORT_ROWS = 50_000L;

    private final ExportMapper exportMapper;
    private final ObjectMapper objectMapper;
    private final RateLimitService rateLimitService;
    private final ApplicationEventPublisher eventPublisher;
    private final FileStorage exportStorage;
    private final AccountWriteGuard accountWriteGuard;

    public ExportServiceImpl(ExportMapper exportMapper, ObjectMapper objectMapper,
            RateLimitService rateLimitService, ApplicationEventPublisher eventPublisher,
            @Qualifier("exportFileStorage") FileStorage exportStorage,
            AccountWriteGuard accountWriteGuard) {
        this.exportMapper = exportMapper;
        this.objectMapper = objectMapper;
        this.rateLimitService = rateLimitService;
        this.eventPublisher = eventPublisher;
        this.exportStorage = exportStorage;
        this.accountWriteGuard = accountWriteGuard;
    }

    /** 创建任务并投递到异步线程池，立即返回 RUNNING 状态。 */
    public ExportTaskVO create(ExportRequest request) {
        long userId = RequestContext.requireUserId();
        rateLimitService.checkUser("export", userId, 5, Duration.ofHours(1));
        String scope = request.scope().trim().toUpperCase(Locale.ROOT);
        String format = request.format().trim().toUpperCase(Locale.ROOT);

        ExportTaskEntity task = new ExportTaskEntity();
        task.userId = userId;
        task.scope = scope;
        task.format = format;
        exportMapper.insertTask(task);

        try {
            eventPublisher.publishEvent(new ExportRequestedEvent(userId, task.id, scope, format));
        } catch (RuntimeException ex) {
            task.status = "FAILED";
            task.progress = 0;
            task.errorType = "QUEUE_REJECTED";
            exportMapper.updateTask(task);
            log.warn("export queue rejected, task={}: {}", task.id, ex.getMessage());
            throw new BizException(ErrorCode.INTERNAL_ERROR, "导出任务繁忙，请稍后重试");
        }
        return toVO(exportMapper.findById(userId, task.id));
    }

    /** 异步线程实际生成文件；失败时把任务置为 FAILED，不向工作线程抛出。 */
    public void generate(long userId, long taskId, String scope, String format) {
        ExportTaskEntity task = exportMapper.findById(userId, taskId);
        if (task == null || !"RUNNING".equals(task.status)) {
            return;
        }
        // 注销是物理删除：异步任务开始前和上传前都确认用户行仍存在，避免删除后重新生成文件。
        if (!accountWriteGuard.exists(userId)) {
            log.warn("export task {} discarded because user {} no longer exists", taskId, userId);
            return;
        }
        Path tempFile = null;
        String uploadedKey = null;
        try {
            ExportBundle bundle = buildBundle(userId, scope);
            String extension = "JSON".equals(format) ? "json" : "csv";
            tempFile = Files.createTempFile("offerdesk-export-", "." + extension);
            if ("JSON".equals(format)) {
                writeJson(tempFile, bundle.entities());
            } else {
                writeCsv(tempFile, bundle.jobs(), bundle.applications());
            }
            if (!accountWriteGuard.exists(userId)) {
                log.warn("export task {} discarded before upload because user {} was deleted", taskId, userId);
                return;
            }

            String fileKey = userId + "/" + task.id + "." + extension;
            String contentType = "JSON".equals(format) ? "application/json" : "text/csv;charset=UTF-8";
            try (InputStream input = Files.newInputStream(tempFile)) {
                exportStorage.put(fileKey, input, Files.size(tempFile), contentType);
            }
            uploadedKey = fileKey;

            task.status = "DONE";
            task.progress = 100;
            task.fileKey = fileKey;
            task.rowCount = "JSON".equals(format) ? bundle.rowCount() : bundle.jobs().size()
                    + bundle.applications().size();
            task.expiresAt = LocalDateTime.now(ZoneOffset.UTC).plusHours(EXPIRES_HOURS);
            exportMapper.updateTask(task);
        } catch (IOException | RuntimeException ex) {
            log.error("export task {} failed", taskId, ex);
            if (uploadedKey != null) {
                try {
                    exportStorage.delete(uploadedKey);
                } catch (StorageException deleteEx) {
                    log.warn("delete failed export object {} failed: {}", uploadedKey, deleteEx.getMessage());
                }
            }
            task.status = "FAILED";
            task.progress = 0;
            task.errorType = ex.getClass().getSimpleName();
            try {
                exportMapper.updateTask(task);
            } catch (Exception updateEx) {
                log.error("mark export task {} failed", taskId, updateEx);
            }
        } finally {
            if (tempFile != null) {
                deleteQuietly(tempFile);
            }
        }
    }

    public ExportListResponse list() {
        long userId = RequestContext.requireUserId();
        return new ExportListResponse(exportMapper.listByUser(userId, TASK_LIMIT).stream()
                .map(this::toVO).toList());
    }

    public ExportTaskVO get(long exportId) {
        long userId = RequestContext.requireUserId();
        ExportTaskEntity task = exportMapper.findById(userId, exportId);
        if (task == null) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        return toVO(task);
    }

    /**
     * 下载导出文件。过期的文件不再返回，提示重新导出。
     */
    public ExportFile download(long exportId) {
        long userId = RequestContext.requireUserId();
        ExportTaskEntity task = exportMapper.findById(userId, exportId);
        if (task == null) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        if (!"DONE".equals(task.status) || task.fileKey == null) {
            throw new BizException(ErrorCode.INVALID_PARAM, "导出文件尚未生成");
        }
        if (task.expiresAt != null && !task.expiresAt.isAfter(LocalDateTime.now(ZoneOffset.UTC))) {
            throw new BizException(ErrorCode.INVALID_PARAM, "导出文件已过期，请重新导出");
        }
        String extension = "CSV".equals(task.format) ? "csv" : "json";
        String contentType = "CSV".equals(task.format) ? "text/csv;charset=UTF-8" : "application/json";
        try {
            if (!exportStorage.exists(task.fileKey)) {
                throw new BizException(ErrorCode.NOT_FOUND, "导出文件不存在");
            }
            long size = exportStorage.size(task.fileKey);
            return new ExportFile(exportStorage.resource(task.fileKey), size,
                    "offerdesk-export-" + task.id + "." + extension, contentType);
        } catch (StorageException ex) {
            log.warn("read export {} failed: {}", task.fileKey, ex.getMessage());
            throw new BizException(ErrorCode.INTERNAL_ERROR, "导出文件读取失败");
        }
    }

    private ExportBundle buildBundle(long userId, String scope) {
        long totalRows = exportMapper.countExportRows(userId);
        if (totalRows > MAX_EXPORT_ROWS) {
            throw new IllegalStateException("导出数据超过 " + MAX_EXPORT_ROWS
                    + " 行，请缩小导出范围后重试");
        }
        boolean includeApplications = "ALL".equals(scope) || "APPLICATIONS".equals(scope);
        boolean includeJobs = "ALL".equals(scope) || "JOBS".equals(scope);

        List<Map<String, Object>> jobs = includeJobs ? exportMapper.listJobs(userId) : List.of();
        List<Map<String, Object>> applications = includeApplications
                ? exportMapper.listApplications(userId) : List.of();
        Map<String, List<Map<String, Object>>> requirementsByJob = groupRequirements(
                includeJobs ? exportMapper.listRequirements(userId) : List.of());
        for (Map<String, Object> job : jobs) {
            job.put("requirements", requirementsByJob.getOrDefault(String.valueOf(job.get("id")), List.of()));
        }

        List<Map<String, Object>> events = includeApplications ? exportMapper.listEvents(userId) : List.of();
        List<Map<String, Object>> interviews = includeApplications
                ? exportMapper.listInterviews(userId) : List.of();
        List<Map<String, Object>> reviews = includeApplications ? exportMapper.listReviews(userId) : List.of();
        List<Map<String, Object>> tasks = includeApplications ? exportMapper.listTasks(userId) : List.of();
        List<Map<String, Object>> resumes = exportMapper.listResumes(userId);
        List<Map<String, Object>> resumeVersions = exportMapper.listResumeVersions(userId);
        List<Map<String, Object>> resumeItems = exportMapper.listResumeItems(userId);
        List<Map<String, Object>> reports = includeJobs ? exportMapper.listMatchReports(userId) : List.of();
        List<Map<String, Object>> aiAnalyses = includeJobs ? exportMapper.listAiAnalyses(userId) : List.of();
        List<Map<String, Object>> jobSources = includeJobs ? exportMapper.listJobSources(userId) : List.of();
        List<Map<String, Object>> jobExtractions = includeJobs
                ? exportMapper.listJobCapabilityExtractions(userId) : List.of();
        List<Map<String, Object>> resumeImports = exportMapper.listResumeImports(userId);
        List<Map<String, Object>> resumeOptimizations = exportMapper.listResumeOptimizations(userId);
        List<Map<String, Object>> careerEvents = exportMapper.listCareerEvents(userId);
        List<Map<String, Object>> careerFeedback = exportMapper.listCareerFeedback(userId);
        List<Map<String, Object>> capabilitySnapshots = exportMapper.listCapabilitySnapshots(userId);
        List<Map<String, Object>> capabilityEvidence = exportMapper.listCapabilityEvidence(userId);
        List<Map<String, Object>> capabilityOverrides = exportMapper.listCapabilityOverrides(userId);
        List<Map<String, Object>> notificationConsents = exportMapper.listNotificationConsents(userId);
        Map<String, Object> profile = exportMapper.findProfile(userId);
        Map<String, Object> reminderSettings = exportMapper.findReminderSettings(userId);

        parseJsonFields(resumeVersions, "item_snapshot");
        parseJsonFields(resumeItems, "skill_tags", "raw_tags");
        parseJsonFields(reports, "items", "gaps", "input_snapshot");
        parseJsonFields(aiAnalyses, "content");
        parseJsonFields(resumeImports, "parsed_snapshot");
        parseJsonFields(resumeOptimizations, "suggestions", "selected_suggestion_ids", "input_snapshot");
        if (profile != null) {
            parseJsonFields(List.of(profile), "target_cities", "target_families");
        }

        Map<String, Object> entities = new LinkedHashMap<>();
        entities.put("user", exportMapper.findUser(userId));
        if (profile != null) {
            entities.put("user_profile", profile);
        }
        entities.put("reminder_settings", reminderSettings);
        entities.put("notification_consents", notificationConsents);
        entities.put("career_events", careerEvents);
        entities.put("career_direction_feedback", careerFeedback);
        entities.put("resumes", resumes);
        entities.put("resume_versions", resumeVersions);
        entities.put("resume_items", resumeItems);
        entities.put("resume_imports", resumeImports);
        entities.put("resume_optimizations", resumeOptimizations);
        entities.put("user_capability_snapshots", capabilitySnapshots);
        entities.put("user_capability_evidence", capabilityEvidence);
        entities.put("user_capability_overrides", capabilityOverrides);
        entities.put("capabilities", capabilities(resumeItems));
        if (includeJobs) {
            entities.put("jobs", jobs);
            entities.put("job_sources", jobSources);
            entities.put("job_capability_extractions", jobExtractions);
            entities.put("match_reports", reports);
            entities.put("ai_analyses", aiAnalyses);
        }
        if (includeApplications) {
            entities.put("applications", applications);
            entities.put("application_events", events);
            entities.put("interviews", interviews);
            entities.put("reviews", reviews);
            entities.put("tasks", tasks);
        }

        int rowCount = countEntities(entities);
        return new ExportBundle(entities, jobs, applications, rowCount);
    }

    private Map<String, List<Map<String, Object>>> groupRequirements(List<Map<String, Object>> requirements) {
        Map<String, List<Map<String, Object>>> grouped = new LinkedHashMap<>();
        for (Map<String, Object> requirement : requirements) {
            grouped.computeIfAbsent(String.valueOf(requirement.get("job_id")), key -> new ArrayList<>())
                    .add(requirement);
        }
        return grouped;
    }

    private List<Map<String, Object>> capabilities(List<Map<String, Object>> resumeItems) {
        Map<String, Integer> counts = new TreeMap<>();
        for (Map<String, Object> item : resumeItems) {
            // capabilities 只统计有效条目；删除的条目仍保留在 resume_items 里供完整导出。
            if (item.get("deleted_at") != null) {
                continue;
            }
            Object tags = item.get("skill_tags");
            if (tags instanceof JsonNode node && node.isArray()) {
                for (JsonNode tag : node) {
                    String value = tag.asText("").trim();
                    if (!value.isEmpty()) {
                        counts.merge(value, 1, Integer::sum);
                    }
                }
            }
        }
        List<Map<String, Object>> result = new ArrayList<>();
        counts.forEach((name, count) -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("name", name);
            row.put("count", count);
            result.add(row);
        });
        return result;
    }

    private void parseJsonFields(List<Map<String, Object>> rows, String... fields) {
        for (Map<String, Object> row : rows) {
            for (String field : fields) {
                Object value = row.get(field);
                if (value instanceof String text && !text.isBlank()) {
                    try {
                        row.put(field, objectMapper.readTree(text));
                    } catch (Exception ignored) {
                        // 保留原始字符串，导出不因单个字段失败。
                    }
                }
            }
        }
    }

    private int countEntities(Map<String, Object> entities) {
        int total = 0;
        for (Map.Entry<String, Object> entry : entities.entrySet()) {
            if (entry.getValue() instanceof List<?> list && !"capabilities".equals(entry.getKey())) {
                total += list.size();
            }
            if ("jobs".equals(entry.getKey()) && entry.getValue() instanceof List<?> jobs) {
                for (Object job : jobs) {
                    if (job instanceof Map<?, ?> map && map.get("requirements") instanceof List<?> reqs) {
                        total += reqs.size();
                    }
                }
            }
        }
        return total;
    }

    private void writeJson(Path file, Map<String, Object> entities) throws IOException {
        Map<String, Object> document = new LinkedHashMap<>();
        document.put("schema_version", "v1.10");
        document.put("exported_at", OffsetDateTime.now(ZoneOffset.UTC).toString());
        document.put("entities", entities);
        Files.writeString(file, objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(document),
                StandardCharsets.UTF_8);
    }

    private void writeCsv(Path file, List<Map<String, Object>> jobs,
            List<Map<String, Object>> applications) throws IOException {
        try (BufferedWriter writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
            writer.write('\uFEFF');
            writer.write("record_type,job_id,application_id,company,title,city,salary_range,deadline,"
                    + "decision,status,applied_at,match_score\r\n");
            for (Map<String, Object> job : jobs) {
                writeRow(writer, List.of(
                        "JOB", value(job, "id"), "", value(job, "company"), value(job, "title"),
                        value(job, "city"), value(job, "salary_range"), value(job, "deadline"),
                        value(job, "decision"), "", "", value(job, "match_score")));
            }
            for (Map<String, Object> application : applications) {
                writeRow(writer, List.of(
                        "APPLICATION", value(application, "job_id"), value(application, "id"),
                        "", "", "", "", "", "", value(application, "current_status"),
                        value(application, "applied_at"), value(application, "match_score")));
            }
        }
    }

    private void writeRow(BufferedWriter writer, List<String> values) throws IOException {
        writer.write(CsvWriter.row(values));
        writer.write("\r\n");
    }

    private String value(Map<String, Object> row, String key) {
        Object value = row.get(key);
        return value == null ? "" : String.valueOf(value);
    }

    private void deleteQuietly(Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException ex) {
            log.warn("delete partial export {} failed: {}", file, ex.getMessage());
        }
    }

    private ExportTaskVO toVO(ExportTaskEntity task) {
        // 相对 servers 中的 base URL（含 /api/v1），前端直接拼接即可。
        String downloadUrl = "DONE".equals(task.status)
                ? "/exports/" + task.id + "/download" : null;
        return new ExportTaskVO(
                Long.toString(task.id),
                task.scope,
                task.format,
                task.status,
                task.progress == null ? 0 : task.progress,
                task.rowCount,
                downloadUrl,
                UserTime.toOffset(task.expiresAt),
                UserTime.toOffset(task.createdAt));
    }

private record ExportBundle(Map<String, Object> entities, List<Map<String, Object>> jobs,
            List<Map<String, Object>> applications, int rowCount) {
    }

}
