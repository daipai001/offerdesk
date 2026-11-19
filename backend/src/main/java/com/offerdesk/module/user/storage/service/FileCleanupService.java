package com.offerdesk.module.user.storage.service;

import com.offerdesk.common.storage.FileStorage;
import com.offerdesk.common.util.Strings;
import com.offerdesk.module.user.storage.domain.entity.FileCleanupTaskEntity;
import com.offerdesk.module.user.storage.mapper.FileCleanupMapper;
import com.offerdesk.module.user.storage.support.AvatarStorage;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 注销文件清理 outbox：先登记任务，数据库删除成功后再执行；失败按指数退避重试。
 *
 * <p>解决“purge_user 已提交、OSS/本地磁盘短暂故障导致简历/导出/头像永久残留”的问题。
 * 任务只存 storage_type + prefix，不存文件内容。
 */
@Service
public class FileCleanupService {

    private static final Logger log = LoggerFactory.getLogger(FileCleanupService.class);
    private static final int BATCH_SIZE = 100;
    private static final int MAX_ATTEMPTS = 10;

    private final FileCleanupMapper mapper;
    private final FileStorage exportStorage;
    private final FileStorage resumeStorage;
    private final AvatarStorage avatarStorage;

    public FileCleanupService(FileCleanupMapper mapper,
            @Qualifier("exportFileStorage") FileStorage exportStorage,
            @Qualifier("resumeFileStorage") FileStorage resumeStorage,
            AvatarStorage avatarStorage) {
        this.mapper = mapper;
        this.exportStorage = exportStorage;
        this.resumeStorage = resumeStorage;
        this.avatarStorage = avatarStorage;
    }

    /** 注销前登记三个清理目标；与 purge_user 分开，失败时任务仍是 WAITING。 */
    @Transactional
    public void enqueue(long userId) {
        mapper.enqueue(userId, "export", userId + "/");
        mapper.enqueue(userId, "resume", userId + "/");
        mapper.enqueue(userId, "avatar", "");
    }

    /** 数据库删除成功后立即尝试一次；失败留给定时任务继续重试。 */
    public void readyAndRun(long userId) {
        mapper.markReadyForUser(userId);
        for (FileCleanupTaskEntity task : mapper.listPendingForUser(userId)) {
            deleteTask(task);
        }
    }

    /** 定时补偿：推进崩溃遗留的 WAITING，并处理到期重试任务。 */
    public void cleanup() {
        try {
            mapper.promoteOrphans();
        } catch (Exception ex) {
            log.warn("promote file cleanup tasks failed: {}", ex.getMessage());
        }
        List<FileCleanupTaskEntity> tasks = mapper.listReady(LocalDateTime.now(ZoneOffset.UTC), BATCH_SIZE);
        for (FileCleanupTaskEntity task : tasks) {
            deleteTask(task);
        }
    }

    private void deleteTask(FileCleanupTaskEntity task) {
        try {
            switch (task.storageType) {
                case "export" -> exportStorage.deletePrefix(task.prefix);
                case "resume" -> resumeStorage.deletePrefix(task.prefix);
                case "avatar" -> avatarStorage.deleteAllForUser(task.userId);
                default -> throw new IllegalStateException("unknown storage type: " + task.storageType);
            }
            mapper.markDone(task.id);
        } catch (Exception ex) {
            int attempts = task.attempts == null ? 1 : task.attempts + 1;
            boolean exhausted = attempts >= MAX_ATTEMPTS;
            String error = Strings.truncate(ex.getMessage() == null ? ex.getClass().getSimpleName()
                    : ex.getMessage(), 240);
            LocalDateTime nextRetryAt = exhausted ? null
                    : LocalDateTime.now(ZoneOffset.UTC).plusMinutes(Math.min(24 * 60, 5L << Math.min(attempts, 8)));
            mapper.markFailure(task.id, exhausted ? "FAILED" : "READY", error, nextRetryAt);
            log.warn("file cleanup task {} ({}) failed, attempts={}, exhausted={}: {}",
                    task.id, task.storageType, attempts, exhausted, error);
        }
    }
}
