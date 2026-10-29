package com.offerdesk.user.service;

import com.offerdesk.user.entity.ExportTaskEntity;
import com.offerdesk.user.entity.ResumeImportEntity;
import com.offerdesk.user.mapper.ExportMapper;
import com.offerdesk.user.mapper.ResumeImportMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * 本地文件生命周期清理：导出文件 24 小时过期，简历导入原文 7 天过期。
 * 过期后删除磁盘文件，并清空数据库中的原文/快照，避免隐私数据长期残留。
 */
@Service
public class StorageCleanupService {

    private static final Logger log = LoggerFactory.getLogger(StorageCleanupService.class);
    private static final int BATCH_SIZE = 100;

    private final ExportMapper exportMapper;
    private final ResumeImportMapper resumeImportMapper;
    private final Path exportRoot;
    private final Path resumeRoot;

    public StorageCleanupService(ExportMapper exportMapper, ResumeImportMapper resumeImportMapper,
            @Value("${offerdesk.storage.export-dir:./data/exports}") String exportDir,
            @Value("${offerdesk.storage.resume-dir:./data/resumes}") String resumeDir) {
        this.exportMapper = exportMapper;
        this.resumeImportMapper = resumeImportMapper;
        this.exportRoot = Paths.get(exportDir).toAbsolutePath().normalize();
        this.resumeRoot = Paths.get(resumeDir).toAbsolutePath().normalize();
    }

    @Scheduled(cron = "${offerdesk.storage.cleanup-cron:0 30 * * * *}", zone = "Asia/Shanghai")
    public void cleanup() {
        try {
            // 进程重启后 RUNNING 任务没有执行者，超过 2 小时统一标记失败。
            exportMapper.markStaleRunningFailed(LocalDateTime.now(ZoneOffset.UTC).minusHours(2));
            cleanupExpiredExports();
            cleanupExpiredResumeImports();
        } catch (Exception ex) {
            log.error("storage cleanup failed", ex);
        }
    }

    private void cleanupExpiredExports() {
        List<ExportTaskEntity> tasks = exportMapper.listExpiredFiles(LocalDateTime.now(ZoneOffset.UTC),
                BATCH_SIZE);
        for (ExportTaskEntity task : tasks) {
            if (task.fileKey == null) {
                continue;
            }
            Path file = exportRoot.resolve(task.fileKey).normalize();
            if (!file.startsWith(exportRoot)) {
                log.warn("skip unsafe export path, task={}", task.id);
                continue;
            }
            if (deleteFile(file)) {
                exportMapper.markExpired(task.id, task.fileKey);
            }
        }
    }

    private void cleanupExpiredResumeImports() {
        List<ResumeImportEntity> imports = resumeImportMapper.listExpired(LocalDateTime.now(ZoneOffset.UTC),
                BATCH_SIZE);
        for (ResumeImportEntity entity : imports) {
            if (entity.storageKey != null) {
                Path file = resumeRoot.resolve(entity.storageKey).normalize();
                if (!file.startsWith(resumeRoot)) {
                    log.warn("skip unsafe resume path, import={}", entity.id);
                    continue;
                }
                if (!deleteFile(file)) {
                    continue;
                }
            }
            resumeImportMapper.markExpired(entity.id);
        }
    }

    /** 文件不存在也视为清理成功；真实的 IO 失败则保留记录等待下次重试。 */
    private boolean deleteFile(Path file) {
        try {
            Files.deleteIfExists(file);
            return true;
        } catch (IOException ex) {
            log.warn("delete expired file {} failed: {}", file, ex.getMessage());
            return false;
        }
    }
}
