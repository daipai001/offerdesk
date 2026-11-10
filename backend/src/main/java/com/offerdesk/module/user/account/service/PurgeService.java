package com.offerdesk.module.user.account.service;

import com.offerdesk.common.api.BizException;
import com.offerdesk.common.api.ErrorCode;
import com.offerdesk.common.storage.FileStorage;
import com.offerdesk.common.storage.StorageException;
import com.offerdesk.module.user.account.mapper.PurgeMapper;
import com.offerdesk.module.user.storage.support.AvatarStorage;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

/**
 * 注销到期清理：同时校验 users.purge_at 与 deletion_requests.purge_at。
 * 到期后调用 purge_user 物理删除业务数据，并清理头像、简历原文和导出对象。
 * 导出记录、注销工单保留为脱敏记录，审计日志匿名化。
 */
@Service
public class PurgeService {

    private static final Logger log = LoggerFactory.getLogger(PurgeService.class);
    private static final int BATCH_SIZE = 20;

    private final PurgeMapper purgeMapper;
    private final AvatarStorage avatarStorage;
    private final FileStorage exportStorage;
    private final FileStorage resumeStorage;

    public PurgeService(PurgeMapper purgeMapper, AvatarStorage avatarStorage,
            @Qualifier("exportFileStorage") FileStorage exportStorage,
            @Qualifier("resumeFileStorage") FileStorage resumeStorage) {
        this.purgeMapper = purgeMapper;
        this.avatarStorage = avatarStorage;
        this.exportStorage = exportStorage;
        this.resumeStorage = resumeStorage;
    }

    /**
     * 扫描并清理 purge_at 已到期的待注销用户。单个用户失败不影响其余用户。
     */
    public int purgeDue() {
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        List<Long> userIds = purgeMapper.listDueUserIds(now, BATCH_SIZE);
        int purged = 0;
        for (Long userId : userIds) {
            try {
                purgeUser(userId);
                purged++;
            } catch (BizException ex) {
                // 调度期间工单被撤销或 purge_at 未到，跳过即可。
                log.info("skip purge user {}: {}", userId, ex.getMessage());
            } catch (Exception ex) {
                log.error("purge user {} failed", userId, ex);
            }
        }
        if (purged > 0) {
            log.info("purged users: {}", purged);
        }
        return purged;
    }

    /**
     * 清理单个用户。users.purge_at 与工单 purge_at 任一未到或工单缺失时返回 40905。
     */
    public void purgeUser(long userId) {
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        LocalDateTime userPurgeAt = purgeMapper.findUserPurgeAt(userId);
        Map<String, Object> ticket = purgeMapper.findTicketSummary(userId);
        long ticketCount = toLong(ticket.get("ticket_count"));
        LocalDateTime ticketPurgeAt = toDateTime(ticket.get("min_purge_at"));

        // 用户表与删除工单表都必须到期，缺失工单同样拒绝清理。
        if (userPurgeAt == null || userPurgeAt.isAfter(now) || ticketCount == 0
                || ticketPurgeAt == null || ticketPurgeAt.isAfter(now)) {
            throw new BizException(ErrorCode.COOLING_NOT_EXPIRED);
        }

        purgeMapper.purgeUser(userId);
        deletePrefixQuietly(exportStorage, userId + "/", "export", userId);
        deletePrefixQuietly(resumeStorage, userId + "/", "resume", userId);
        avatarStorage.deleteAllForUser(userId);
        log.info("user {} purged", userId);
    }

    private void deletePrefixQuietly(FileStorage storage, String prefix, String type, long userId) {
        try {
            storage.deletePrefix(prefix);
        } catch (StorageException ex) {
            // 数据库已经删除，文件清理失败只记录日志，避免阻断注销流程。
            log.warn("delete {} files for user {} failed: {}", type, userId, ex.getMessage());
        }
    }

    private long toLong(Object value) {
        return value instanceof Number number ? number.longValue() : 0L;
    }

    private LocalDateTime toDateTime(Object value) {
        if (value instanceof LocalDateTime dateTime) {
            return dateTime;
        }
        if (value instanceof Timestamp timestamp) {
            return timestamp.toLocalDateTime();
        }
        if (value instanceof OffsetDateTime dateTime) {
            return dateTime.withOffsetSameInstant(ZoneOffset.UTC).toLocalDateTime();
        }
        return null;
    }
}
