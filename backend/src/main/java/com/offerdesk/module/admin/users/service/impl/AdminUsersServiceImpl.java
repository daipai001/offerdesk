package com.offerdesk.module.admin.users.service.impl;

import com.offerdesk.module.admin.users.service.AdminUsersService;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.offerdesk.module.admin.audit.domain.entity.AuditLogEntity;
import com.offerdesk.module.admin.requests.domain.entity.DeletionRowEntity;
import com.offerdesk.module.admin.requests.domain.entity.ExportRowEntity;
import com.offerdesk.module.admin.users.domain.entity.UserRowEntity;
import com.offerdesk.module.admin.requests.mapper.AdminDataRequestMapper;
import com.offerdesk.module.admin.users.mapper.AdminUsersMapper;
import com.offerdesk.module.admin.auth.security.AdminContext;
import com.offerdesk.module.admin.audit.domain.vo.AuditLogVO;
import com.offerdesk.module.admin.requests.domain.vo.DeletionRequestVO;
import com.offerdesk.module.admin.requests.domain.vo.ExportRequestVO;
import com.offerdesk.module.admin.users.domain.vo.UserDataRequestVO;
import com.offerdesk.module.admin.users.domain.vo.UserDetailVO;
import com.offerdesk.module.admin.users.domain.vo.UserPageVO;
import com.offerdesk.module.admin.users.domain.vo.UserSummaryVO;
import com.offerdesk.common.api.BizException;
import com.offerdesk.common.api.ErrorCode;
import com.offerdesk.common.paging.CursorCodec;
import com.offerdesk.module.user.account.mapper.UserMapper;
import com.offerdesk.module.user.export.event.ExportRequestedEvent;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.offerdesk.common.util.AfterCommit;
import com.offerdesk.module.admin.audit.service.AdminAuditService;
import com.offerdesk.module.user.account.service.AccountService;
import com.offerdesk.module.user.export.service.ExportService;

import com.offerdesk.common.util.Strings;
import com.offerdesk.common.paging.PageSupport;
import com.offerdesk.module.admin.auth.security.AdminPermissions;
/**
 * 管理端用户目录与账号状态。
 *
 * <p>三条安全约定：
 * <ol>
 *   <li>出参一律脱敏：本类产出的 VO 里不允许出现 openid 原文、简历与 JD 内容；</li>
 *   <li>写操作先要求权限码（拦截器已拦一次，这里按资源再确认一次，防新增接口漏挂注解），
 *       再把动作写进 audit_logs，审计与业务同事务；</li>
 *   <li>时间一律用 UTC 写入（会话时区 +00:00），与用户端 AccountService / 清理任务同一口径，
 *       否则用户表的 purge_at 比较会错位。</li>
 * </ol>
 */
@Service
public class AdminUsersServiceImpl implements AdminUsersService {

    private static final Logger log = LoggerFactory.getLogger(AdminUsersServiceImpl.class);
    private static final int RECENT_AUDIT_LIMIT = 5;
    private static final int RECENT_REQUEST_LIMIT = 10;
    private static final Duration COOLING_DURATION = Duration.ofDays(7);

    private static final Set<String> USER_STATUSES = Set.of("ACTIVE", "DISABLED", "PENDING_DELETE", "DELETED");
    private static final Set<String> CONSENT_FILTERS = Set.of("EXTERNAL", "WECHAT");
    private static final Set<String> EXPORT_FORMATS = Set.of("JSON", "CSV");

    private final AdminUsersMapper adminUsersMapper;
    private final AdminDataRequestMapper adminDataRequestMapper;
    /** 复用用户端 Mapper：锁行与注销状态同步必须与用户端同一套 SQL，避免语义分叉。 */
    private final UserMapper userMapper;
    private final AdminAuditService adminAuditService;
    private final ObjectMapper objectMapper;
    /** 导出工单创建后要投递异步生成事件（与用户端 ExportService 同一套消费链路）。 */
    private final ApplicationEventPublisher eventPublisher;

    public AdminUsersServiceImpl(AdminUsersMapper adminUsersMapper,
            AdminDataRequestMapper adminDataRequestMapper, UserMapper userMapper,
            AdminAuditService adminAuditService, ObjectMapper objectMapper,
            ApplicationEventPublisher eventPublisher) {
        this.adminUsersMapper = adminUsersMapper;
        this.adminDataRequestMapper = adminDataRequestMapper;
        this.userMapper = userMapper;
        this.adminAuditService = adminAuditService;
        this.objectMapper = objectMapper;
        this.eventPublisher = eventPublisher;
    }

    // ------------------------------------------------------------------
    // 读
    // ------------------------------------------------------------------

    /** 用户列表：q/status/consent 筛选 + created_at 倒序游标分页。 */
    public UserPageVO list(String q, String openid, String status, String consent, String cursor,
            Integer limit, Integer offset) {
        String statusFilter = Strings.blankToNull(status);
        if (statusFilter != null && !USER_STATUSES.contains(statusFilter)) {
            throw new BizException(ErrorCode.INVALID_PARAM, "status 非法");
        }
        String consentFilter = Strings.blankToNull(consent);
        if (consentFilter != null && !CONSENT_FILTERS.contains(consentFilter)) {
            throw new BizException(ErrorCode.INVALID_PARAM, "consent 非法");
        }
        int pageSize = PageSupport.pageSize(limit);

        PageSupport.CursorPoint cursorPoint = PageSupport.decodeCursor(cursor);
        LocalDateTime cursorCreatedAt = cursorPoint.createdAt();
        Long cursorId = cursorPoint.id();

        String qFilter = Strings.blankToNull(q);
        String openidFilter = Strings.blankToNull(openid);
        boolean consentExternal = "EXTERNAL".equals(consentFilter);
        boolean consentWechat = "WECHAT".equals(consentFilter);
        int pageOffset = offset == null || offset < 0 ? 0 : offset;
        if (offset != null) {
            cursorCreatedAt = null;
            cursorId = null;
        }

        List<UserRowEntity> rows = adminUsersMapper.list(qFilter, openidFilter, statusFilter,
                consentExternal, consentWechat, cursorCreatedAt, cursorId, pageSize + 1, pageOffset);
        boolean hasMore = rows.size() > pageSize;
        if (hasMore) {
            rows = rows.subList(0, pageSize);
        }
        String nextCursor = null;
        if (hasMore && !rows.isEmpty()) {
            UserRowEntity last = rows.get(rows.size() - 1);
            nextCursor = CursorCodec.encode(last.createdAt.toString(), last.id);
        }
        long total = adminUsersMapper.count(qFilter, openidFilter, statusFilter, consentExternal, consentWechat);
        return new UserPageVO(rows.stream().map(UserSummaryVO::of).toList(), nextCursor, total);
    }

    /** 用户详情：脱敏摘要 + 简历条目数 + 最近审计 + 数据工单。 */
    public UserDetailVO detail(long userId) {
        UserRowEntity row = requireUser(userId);
        List<AuditLogVO> recentAudit = adminUsersMapper.recentAudit(userId, RECENT_AUDIT_LIMIT).stream()
                .map(entity -> AuditLogVO.of(entity, objectMapper))
                .toList();
        return UserDetailVO.of(row, recentAudit, dataRequestsOf(userId));
    }

    /** 导出与删除工单合并、按创建时间倒序取最近若干条。 */
    private List<UserDataRequestVO> dataRequestsOf(long userId) {
        List<UserDataRequestVO> merged = new ArrayList<>();
        adminDataRequestMapper.findExportsByUser(userId, RECENT_REQUEST_LIMIT).stream()
                .map(UserDataRequestVO::of)
                .forEach(merged::add);
        adminDataRequestMapper.findDeletionsByUser(userId, RECENT_REQUEST_LIMIT).stream()
                .map(UserDataRequestVO::of)
                .forEach(merged::add);
        merged.sort(Comparator.comparing(UserDataRequestVO::createdAt,
                Comparator.nullsLast(Comparator.reverseOrder())));
        return merged.size() > RECENT_REQUEST_LIMIT ? merged.subList(0, RECENT_REQUEST_LIMIT) : merged;
    }

    // ------------------------------------------------------------------
    // 写（全部落审计，事务内）
    // ------------------------------------------------------------------

    /** 禁用/启用：注销流程中的用户不可操作；重复设置同状态幂等成功。 */
    @Transactional
    public UserSummaryVO updateStatus(long userId, String status, String reason, String ip) {
        AdminContext.requirePermission(AdminPermissions.USER_STATUS);
        if (!"ACTIVE".equals(status) && !"DISABLED".equals(status)) {
            throw new BizException(ErrorCode.INVALID_PARAM, "status 只支持 ACTIVE 或 DISABLED");
        }
        UserRowEntity before = requireUser(userId);
        if ("PENDING_DELETE".equals(before.status) || "DELETED".equals(before.status)) {
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION, "注销流程中的用户不可禁用或启用");
        }
        String reasonFiltered = Strings.blankToNull(reason);
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        if ("DISABLED".equals(status)) {
            adminUsersMapper.updateStatus(userId, "DISABLED", now, reasonFiltered, AdminContext.requireAdminId());
        } else {
            // 启用：三个 disabled_* 列一并清空，避免详情页残留上次禁用原因
            adminUsersMapper.updateStatus(userId, "ACTIVE", null, null, null);
        }
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("from", before.status);
        meta.put("to", status);
        if (reasonFiltered != null) {
            meta.put("reason", reasonFiltered);
        }
        adminAuditService.log(userId, "USER_STATUS_UPDATE", "USER", userId, "SUCCESS", meta, ip);
        return UserSummaryVO.of(requireUser(userId));
    }

    /** 创建导出工单：同一用户同时只允许一张进行中的工单。 */
    @Transactional
    public ExportRequestVO createExport(long userId, String format, String ip) {
        AdminContext.requirePermission(AdminPermissions.USER_EXPORT);
        String formatFiltered = format == null || format.isBlank()
                ? "JSON" : format.trim().toUpperCase(Locale.ROOT);
        if (!EXPORT_FORMATS.contains(formatFiltered)) {
            throw new BizException(ErrorCode.INVALID_PARAM, "format 只支持 JSON 或 CSV");
        }
        // 锁用户行：并发下避免两个管理员各建一张进行中工单（查重与插入之间没有唯一键兜底）
        if (userMapper.lockById(userId) == null) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        if (adminDataRequestMapper.findActiveExportId(userId) != null) {
            throw new BizException(ErrorCode.DUPLICATE_RESOURCE, "该用户已有进行中的导出工单");
        }

        ExportRowEntity ticket = new ExportRowEntity();
        ticket.userId = userId;
        ticket.scope = "ALL";
        ticket.format = formatFiltered;
        // 与用户端一致：插入即 RUNNING，由异步线程生成文件；成功后转 DONE
        ticket.status = "RUNNING";
        ticket.requestedByAdminId = AdminContext.requireAdminId();
        adminDataRequestMapper.insertExport(ticket);

        adminAuditService.log(userId, "USER_EXPORT_CREATE", "EXPORT", ticket.id, "SUCCESS",
                Map.of("format", formatFiltered), ip);
        // 工单提交后再投递，避免消费线程读不到未提交的任务；投递失败要回写 FAILED，
        // 否则线程池拒绝/事件异常会让工单永久停在 RUNNING。
        long ticketId = ticket.id;
        AfterCommit.run(() -> {
            try {
                eventPublisher.publishEvent(new ExportRequestedEvent(userId, ticketId, "ALL", formatFiltered));
            } catch (RuntimeException ex) {
                log.error("admin export {} dispatch failed", ticketId, ex);
                try {
                    adminDataRequestMapper.markExportDispatchFailed(ticketId, "DISPATCH_FAILED");
                } catch (RuntimeException markEx) {
                    log.error("admin export {} mark dispatch failed error", ticketId, markEx);
                }
            }
        });
        return ExportRequestVO.of(adminDataRequestMapper.findExportById(ticketId));
    }

    /** 创建删除工单：7 天冷静期，同时同步 users.purge_at 与 PENDING_DELETE。 */
    @Transactional
    public DeletionRequestVO createDeletion(long userId, String reason, String ip) {
        AdminContext.requirePermission(AdminPermissions.USER_DELETE);
        // 锁用户行，串行化同一用户的工单创建与用户端注销申请
        if (userMapper.lockById(userId) == null) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        UserRowEntity row = requireUser(userId);
        if (adminDataRequestMapper.findActiveDeletionId(userId) != null) {
            throw new BizException(ErrorCode.DUPLICATE_RESOURCE, "该用户已有冷静期中的删除工单");
        }
        if ("PENDING_DELETE".equals(row.status) || "DELETED".equals(row.status)) {
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION, "该用户已在注销流程中");
        }

        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        LocalDateTime purgeAt = now.plus(COOLING_DURATION);
        String reasonFiltered = Strings.blankToNull(reason);

        DeletionRowEntity ticket = new DeletionRowEntity();
        ticket.userId = userId;
        ticket.status = "COOLING";
        ticket.reason = reasonFiltered;
        ticket.previousUserStatus = "DISABLED".equals(row.status) ? "DISABLED" : "ACTIVE";
        ticket.requestedByAdminId = AdminContext.requireAdminId();
        ticket.purgeAt = purgeAt;
        ticket.createdAt = now;
        adminDataRequestMapper.insertDeletion(ticket);
        // users.purge_at 必须与工单 purge_at一致：到期清理要两张表同时到期才允许执行
        userMapper.updateDeletion(userId, "PENDING_DELETE", purgeAt);

        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("purge_at", purgeAt.toString());
        meta.put("previous_status", ticket.previousUserStatus);
        if (reasonFiltered != null) {
            meta.put("reason", reasonFiltered);
        }
        adminAuditService.log(userId, "USER_DELETION_CREATE", "DELETION", ticket.id, "SUCCESS", meta, ip);
        return DeletionRequestVO.of(adminDataRequestMapper.findDeletionById(ticket.id));
    }

    // ------------------------------------------------------------------

    private UserRowEntity requireUser(long userId) {
        UserRowEntity row = adminUsersMapper.findById(userId);
        if (row == null) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        return row;
    }

}