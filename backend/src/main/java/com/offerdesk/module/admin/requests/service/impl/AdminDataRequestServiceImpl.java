package com.offerdesk.module.admin.requests.service.impl;

import com.offerdesk.module.admin.requests.service.AdminDataRequestService;

import com.offerdesk.module.admin.requests.domain.entity.DeletionRowEntity;
import com.offerdesk.module.admin.requests.domain.entity.ExportRowEntity;
import com.offerdesk.module.admin.requests.mapper.AdminDataRequestMapper;
import com.offerdesk.module.admin.auth.security.AdminContext;
import com.offerdesk.module.admin.requests.domain.vo.DeletionPageVO;
import com.offerdesk.module.admin.requests.domain.vo.DeletionRequestVO;
import com.offerdesk.module.admin.requests.domain.vo.ExportPageVO;
import com.offerdesk.module.admin.requests.domain.vo.ExportRequestVO;
import com.offerdesk.common.api.BizException;
import com.offerdesk.common.api.ErrorCode;
import com.offerdesk.common.paging.CursorCodec;
import com.offerdesk.common.storage.FileStorage;
import com.offerdesk.module.user.account.domain.entity.UserEntity;
import com.offerdesk.module.user.account.mapper.UserMapper;
import com.offerdesk.module.user.export.event.ExportRequestedEvent;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.offerdesk.common.util.AfterCommit;
import com.offerdesk.module.admin.audit.service.AdminAuditService;

import com.offerdesk.common.paging.PageSupport;
import com.offerdesk.module.admin.auth.security.AdminPermissions;
/**
 * 管理端数据工单（导出 / 删除）的列表与处理。
 *
 * <p>四条业务规则：
 * <ol>
 *   <li>导出交付只允许 DONE —— 文件没生成就不算交付；重试只允许 FAILED / EXPIRED；</li>
 *   <li>删除批准必须在冷静期结束后（否则 40905），批准只是转入 PURGE_QUEUED，
 *       真正的物理删除由定时任务调用 purge_user 完成，接口里不直接删数据；</li>
 *   <li>只有冷静期中的工单可以撤销（CANCELED），撤销时恢复注销前的 ACTIVE / DISABLED 状态；
 *       已批准的工单不再回退，避免与清理任务竞争出现半清理状态；</li>
 *   <li>所有处理动作都写审计（REQUEST_EXPORT_RETRY / REQUEST_EXPORT_DELIVER /
 *       REQUEST_DELETION_APPROVE / REQUEST_DELETION_CANCEL），与业务同事务。</li>
 * </ol>
 */
@Service
public class AdminDataRequestServiceImpl implements AdminDataRequestService {

    private static final Set<String> EXPORT_STATUSES = Set.of(
            "PENDING", "RUNNING", "DONE", "DELIVERED", "FAILED", "EXPIRED");
    private static final Set<String> DELETION_STATUSES = Set.of(
            "COOLING", "PURGE_QUEUED", "PURGED", "CANCELED");

    private static final Logger log = LoggerFactory.getLogger(AdminDataRequestService.class);

    private final AdminDataRequestMapper adminDataRequestMapper;
    private final AdminAuditService adminAuditService;
    /** 撤销注销时恢复账号状态；与用户端共用同一句条件更新，避免语义分叉。 */
    private final UserMapper userMapper;
    private final ApplicationEventPublisher eventPublisher;
    private final FileStorage exportStorage;

    public AdminDataRequestServiceImpl(AdminDataRequestMapper adminDataRequestMapper,
            AdminAuditService adminAuditService, UserMapper userMapper,
            ApplicationEventPublisher eventPublisher,
            @Qualifier("exportFileStorage") FileStorage exportStorage) {
        this.adminDataRequestMapper = adminDataRequestMapper;
        this.adminAuditService = adminAuditService;
        this.userMapper = userMapper;
        this.eventPublisher = eventPublisher;
        this.exportStorage = exportStorage;
    }

    // ------------------------------------------------------------------
    // 导出工单
    // ------------------------------------------------------------------

    public ExportPageVO listExports(String status, String cursor, Integer limit) {
        String statusFilter = validateStatus(status, EXPORT_STATUSES, "status 非法");
        int pageSize = pageSize(limit);
        PageSupport.CursorPoint cursorPoint = PageSupport.decodeCursor(cursor);
        LocalDateTime cursorCreatedAt = cursorPoint.createdAt();
        Long cursorId = cursorPoint.id();

        List<ExportRowEntity> rows = adminDataRequestMapper.listExports(statusFilter, cursorCreatedAt, cursorId,
                pageSize + 1);
        boolean hasMore = rows.size() > pageSize;
        if (hasMore) {
            rows = rows.subList(0, pageSize);
        }
        String nextCursor = null;
        if (hasMore && !rows.isEmpty()) {
            ExportRowEntity last = rows.get(rows.size() - 1);
            nextCursor = CursorCodec.encode(last.createdAt.toString(), last.id);
        }
        long total = adminDataRequestMapper.countExports(statusFilter);
        return new ExportPageVO(rows.stream().map(ExportRequestVO::of).toList(), nextCursor, total);
    }

    public ExportRequestVO exportDetail(long id) {
        return ExportRequestVO.of(requireExport(id));
    }

    /** 重试导出：FAILED / EXPIRED 重新排队，事务提交后再投递异步生成任务。 */
    @Transactional
    public ExportRequestVO retryExport(long id, String ip) {
        AdminContext.requirePermission(AdminPermissions.REQUEST_PROCESS);
        ExportRowEntity ticket = requireExport(id);
        if (ticket.userId == null) {
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION, "用户已清理，无法重新生成导出");
        }
        if (adminDataRequestMapper.markExportRetry(id) == 0) {
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION, "只有失败或已过期的导出可以重试");
        }
        adminAuditService.log(ticket.userId, "REQUEST_EXPORT_RETRY", "EXPORT", id, "SUCCESS",
                Map.of("from", ticket.status), ip);

        String scope = ticket.scope == null ? "ALL" : ticket.scope;
        String format = ticket.format == null ? "JSON" : ticket.format;
        long userId = ticket.userId;
        // 工单落库提交后再投递，保证异步线程能读到 RUNNING 的任务。
        // 此时事务已提交，投递失败无法再回滚，只能补偿为 FAILED，否则工单会永远停在 RUNNING。
        AfterCommit.run(() -> {
            try {
                eventPublisher.publishEvent(new ExportRequestedEvent(userId, id, scope, format));
            } catch (RuntimeException ex) {
                log.error("export {} dispatch failed", id, ex);
                try {
                    adminDataRequestMapper.markExportDispatchFailed(id, "DISPATCH_FAILED");
                } catch (RuntimeException markEx) {
                    log.error("export {} mark dispatch failed error", id, markEx);
                }
            }
        });
        return ExportRequestVO.of(requireExport(id));
    }

    /** 标记交付：只有文件已生成（DONE）的工单才能交付。 */
    @Transactional
    public ExportRequestVO deliverExport(long id, String ip) {
        AdminContext.requirePermission(AdminPermissions.REQUEST_PROCESS);
        ExportRowEntity ticket = requireExport(id);
        if (ticket.fileKey == null || !exportStorage.exists(ticket.fileKey)) {
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION, "导出文件不存在或已过期，不能标记交付");
        }
        if (adminDataRequestMapper.markExportDelivered(id, LocalDateTime.now(ZoneOffset.UTC)) == 0) {
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION, "只有已生成文件的导出才能标记交付");
        }
        adminAuditService.log(ticket.userId, "REQUEST_EXPORT_DELIVER", "EXPORT", id, "SUCCESS",
                Map.of("from", ticket.status), ip);
        return ExportRequestVO.of(requireExport(id));
    }

    // ------------------------------------------------------------------
    // 删除工单
    // ------------------------------------------------------------------

    public DeletionPageVO listDeletions(String status, String cursor, Integer limit) {
        String statusFilter = validateStatus(status, DELETION_STATUSES, "status 非法");
        int pageSize = pageSize(limit);
        PageSupport.CursorPoint cursorPoint = PageSupport.decodeCursor(cursor);
        LocalDateTime cursorCreatedAt = cursorPoint.createdAt();
        Long cursorId = cursorPoint.id();

        List<DeletionRowEntity> rows = adminDataRequestMapper.listDeletions(statusFilter, cursorCreatedAt,
                cursorId, pageSize + 1);
        boolean hasMore = rows.size() > pageSize;
        if (hasMore) {
            rows = rows.subList(0, pageSize);
        }
        String nextCursor = null;
        if (hasMore && !rows.isEmpty()) {
            DeletionRowEntity last = rows.get(rows.size() - 1);
            nextCursor = CursorCodec.encode(last.createdAt.toString(), last.id);
        }
        long total = adminDataRequestMapper.countDeletions(statusFilter);
        return new DeletionPageVO(rows.stream().map(DeletionRequestVO::of).toList(), nextCursor, total);
    }

    public DeletionRequestVO deletionDetail(long id) {
        return DeletionRequestVO.of(requireDeletion(id));
    }

    /**
     * 批准清理：冷静期结束后把 COOLING 工单转入清理队列（PURGE_QUEUED）。
     * 不在这里直接删数据 —— purge_user 是存储过程，交给定时任务批量执行更安全。
     */
    @Transactional
    public DeletionRequestVO approveDeletion(long id, String ip) {
        AdminContext.requirePermission(AdminPermissions.REQUEST_PROCESS);
        DeletionRowEntity ticket = requireDeletion(id);
        if ("PURGED".equals(ticket.status) || "CANCELED".equals(ticket.status)) {
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION, "该工单已结束，无法批准");
        }
        if ("PURGE_QUEUED".equals(ticket.status)) {
            return DeletionRequestVO.of(ticket);
        }
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        if (ticket.purgeAt == null || ticket.purgeAt.isAfter(now)) {
            throw new BizException(ErrorCode.COOLING_NOT_EXPIRED, "冷静期未结束");
        }
        if (adminDataRequestMapper.markDeletionApproved(id, AdminContext.requireAdminId(), now) == 0) {
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION, "工单状态已变更，请刷新后重试");
        }
        adminAuditService.log(ticket.userId, "REQUEST_DELETION_APPROVE", "DELETION", id, "SUCCESS",
                Map.of("purge_at", ticket.purgeAt.toString()), ip);
        return DeletionRequestVO.of(requireDeletion(id));
    }

    /**
     * 撤销注销：驳回冷静期中的工单，并把账号恢复为注销前的 ACTIVE / DISABLED 状态。
     * 已批准的工单（PURGE_QUEUED / PURGED）不可撤销 —— 清理任务随时可能执行，
     * 回退会让同一个账号出现「部分数据已删、状态却是 ACTIVE」的裂开状态。
     */
    @Transactional
    public DeletionRequestVO cancelDeletion(long id, String ip) {
        AdminContext.requirePermission(AdminPermissions.REQUEST_PROCESS);
        DeletionRowEntity ticket = requireDeletion(id);
        if ("CANCELED".equals(ticket.status)) {
            return DeletionRequestVO.of(ticket);
        }
        if (!"COOLING".equals(ticket.status)) {
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION, "只有冷静期中的工单可以撤销");
        }
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        if (adminDataRequestMapper.markDeletionCanceled(id, AdminContext.requireAdminId(), now) == 0) {
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION, "工单状态已变更，请刷新后重试");
        }
        if (ticket.userId != null && ticket.purgeAt != null) {
            String restoreStatus = "DISABLED".equals(ticket.previousUserStatus) ? "DISABLED" : "ACTIVE";
            // 条件更新：只有用户仍停在本次工单的清理时间上才恢复；恢复目标保留注销前状态。
            if (userMapper.restoreFromDeletion(ticket.userId, ticket.purgeAt, restoreStatus) == 0) {
                UserEntity user = userMapper.findById(ticket.userId);
                if (user == null || "PENDING_DELETE".equals(user.status)) {
                    // 用户仍处于待注销状态却没有恢复成功，继续提交会让账号卡死；抛异常回滚工单状态。
                    throw new BizException(ErrorCode.ILLEGAL_TRANSITION,
                            "账号状态已变化，取消失败；请刷新后重试");
                }
                log.warn("deletion ticket {} canceled but user {} already left PENDING_DELETE",
                        id, ticket.userId);
            }
        }
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("from", ticket.status);
        meta.put("restored_status",
                "DISABLED".equals(ticket.previousUserStatus) ? "DISABLED" : "ACTIVE");
        if (ticket.purgeAt != null) {
            meta.put("purge_at", ticket.purgeAt.toString());
        }
        adminAuditService.log(ticket.userId, "REQUEST_DELETION_CANCEL", "DELETION", id, "SUCCESS",
                meta, ip);
        return DeletionRequestVO.of(requireDeletion(id));
    }

    // ------------------------------------------------------------------

    private ExportRowEntity requireExport(long id) {
        ExportRowEntity row = adminDataRequestMapper.findExportById(id);
        if (row == null) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        return row;
    }

    private DeletionRowEntity requireDeletion(long id) {
        DeletionRowEntity row = adminDataRequestMapper.findDeletionById(id);
        if (row == null) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        return row;
    }

    private String validateStatus(String status, Set<String> allowed, String message) {
        String filter = status == null || status.isBlank() ? null : status.trim();
        if (filter != null && !allowed.contains(filter)) {
            throw new BizException(ErrorCode.INVALID_PARAM, message);
        }
        return filter;
    }

    private int pageSize(Integer limit) {
        return PageSupport.pageSize(limit);
    }
}