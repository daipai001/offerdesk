package com.offerdesk.module.user.storage.service;

import com.offerdesk.common.storage.FileStorage;
import com.offerdesk.common.storage.StorageException;
import com.offerdesk.module.user.export.domain.entity.ExportTaskEntity;
import com.offerdesk.module.user.resume.domain.entity.ResumeImportEntity;
import com.offerdesk.module.user.export.mapper.ExportMapper;
import com.offerdesk.module.user.resume.mapper.ResumeImportMapper;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * 文件生命周期清理：导出文件 24 小时过期，简历导入原文 7 天过期。
 * 过期后删除存储对象，并清空数据库中的原文/快照，避免隐私数据长期残留。
 */
@Service
public class StorageCleanupService {

    private static final Logger log = LoggerFactory.getLogger(StorageCleanupService.class);
    private static final int BATCH_SIZE = 100;

    private final ExportMapper exportMapper;
    private final ResumeImportMapper resumeImportMapper;
    private final FileStorage exportStorage;
    private final FileStorage resumeStorage;
    private final FileCleanupService fileCleanupService;

    public StorageCleanupService(ExportMapper exportMapper, ResumeImportMapper resumeImportMapper,
            @Qualifier("exportFileStorage") FileStorage exportStorage,
            @Qualifier("resumeFileStorage") FileStorage resumeStorage,
            FileCleanupService fileCleanupService) {
        this.exportMapper = exportMapper;
        this.resumeImportMapper = resumeImportMapper;
        this.exportStorage = exportStorage;
        this.resumeStorage = resumeStorage;
        this.fileCleanupService = fileCleanupService;
    }

    @Scheduled(cron = "${offerdesk.storage.cleanup-cron:0 30 * * * *}", zone = "Asia/Shanghai")
    public void cleanup() {
        try {
            // 进程重启前 RUNNING 任务没有执行者，超过 2 小时统一标记失败。
            exportMapper.markStaleRunningFailed(LocalDateTime.now(ZoneOffset.UTC).minusHours(2));
            cleanupExpiredExports();
            cleanupExpiredResumeImports();
            // 注销文件清理的重试也挂在同一个小时任务上，避免再增加一个调度线程。
            fileCleanupService.cleanup();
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
            try {
                exportStorage.delete(task.fileKey);
            } catch (StorageException ex) {
                log.warn("delete expired export {} failed: {}", task.fileKey, ex.getMessage());
                continue;
            }
            exportMapper.markExpired(task.id, task.fileKey);
        }
    }

    private void cleanupExpiredResumeImports() {
        List<ResumeImportEntity> imports = resumeImportMapper.listExpired(LocalDateTime.now(ZoneOffset.UTC),
                BATCH_SIZE);
        for (ResumeImportEntity entity : imports) {
            if (entity.storageKey != null && !entity.storageKey.isBlank()) {
                try {
                    resumeStorage.delete(entity.storageKey);
                } catch (StorageException ex) {
                    log.warn("delete expired resume {} failed: {}", entity.storageKey, ex.getMessage());
                    continue;
                }
            }
            if ("CONFIRMED".equals(entity.status)) {
                resumeImportMapper.clearConfirmedFile(entity.id);
            } else {
                resumeImportMapper.markExpired(entity.id);
            }
        }
    }
}
