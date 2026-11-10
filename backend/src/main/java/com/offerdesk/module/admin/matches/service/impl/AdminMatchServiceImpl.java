package com.offerdesk.module.admin.matches.service.impl;

import com.offerdesk.module.admin.matches.service.AdminMatchService;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.offerdesk.module.admin.matches.domain.entity.MatchReportRowEntity;
import com.offerdesk.module.admin.matches.mapper.AdminMatchMapper;
import com.offerdesk.module.admin.auth.security.AdminContext;
import com.offerdesk.module.admin.matches.domain.vo.MatchReportDetailVO;
import com.offerdesk.module.admin.matches.domain.vo.MatchReportPageVO;
import com.offerdesk.module.admin.matches.domain.vo.MatchReportVO;
import com.offerdesk.module.admin.matches.domain.vo.MatchReviewEventVO;
import com.offerdesk.common.api.BizException;
import com.offerdesk.common.api.ErrorCode;
import com.offerdesk.common.paging.CursorCodec;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.offerdesk.module.admin.audit.service.AdminAuditService;

/**
 * 管理端匹配质量：列表、详情与复核标记。
 *
 * <p>只处理元数据：分数、覆盖、门槛、证据条数、复核状态与备注。
 * items / gaps / input_snapshot 是用户原始内容，管理端既不返回也不记录进审计。
 * 复核历史唯一来源是 audit_logs（action=MATCH_REVIEW），业务表只保留最终状态。
 */
@Service
public class AdminMatchServiceImpl implements AdminMatchService {

    private static final int DEFAULT_PAGE_SIZE = 20;
    private static final int MAX_PAGE_SIZE = 100;
    private static final int HISTORY_LIMIT = 20;
    private static final Set<String> REVIEW_STATUSES = Set.of("PENDING", "REVIEWED", "FLAGGED");

    private final AdminMatchMapper adminMatchMapper;
    private final AdminAuditService adminAuditService;
    private final ObjectMapper objectMapper;

    public AdminMatchServiceImpl(AdminMatchMapper adminMatchMapper, AdminAuditService adminAuditService,
            ObjectMapper objectMapper) {
        this.adminMatchMapper = adminMatchMapper;
        this.adminAuditService = adminAuditService;
        this.objectMapper = objectMapper;
    }

    /** 匹配报告列表：q/用户 ID/review_status/min_score 筛选 + created_at 倒序游标分页。 */
    public MatchReportPageVO list(String q, Long userId, String reviewStatus, Integer minScore,
            String cursor, Integer limit, Integer offset) {
        String statusFilter = validateStatus(reviewStatus);
        if (minScore != null && (minScore < 0 || minScore > 100)) {
            throw new BizException(ErrorCode.INVALID_PARAM, "min_score 必须在 0 到 100 之间");
        }
        if (userId != null && userId <= 0) {
            throw new BizException(ErrorCode.INVALID_PARAM, "user_id 非法");
        }
        int pageSize = pageSize(limit);
        String qFilter = blankToNull(q);

        CursorCodec.Cursor decoded = CursorCodec.decode(cursor);
        LocalDateTime cursorCreatedAt = null;
        Long cursorId = null;
        if (decoded != null) {
            try {
                cursorCreatedAt = LocalDateTime.parse(decoded.createdAt());
            } catch (DateTimeParseException ex) {
                throw new BizException(ErrorCode.INVALID_PARAM, "cursor 非法");
            }
            cursorId = decoded.id();
        }

        List<MatchReportRowEntity> rows = adminMatchMapper.list(qFilter, userId, statusFilter, minScore,
                cursorCreatedAt, cursorId, pageSize + 1, offset == null || offset < 0 ? 0 : offset);
        boolean hasMore = rows.size() > pageSize;
        if (hasMore) {
            rows = rows.subList(0, pageSize);
        }
        String nextCursor = null;
        if (hasMore && !rows.isEmpty()) {
            MatchReportRowEntity last = rows.get(rows.size() - 1);
            nextCursor = CursorCodec.encode(last.createdAt.toString(), last.id);
        }
        long total = adminMatchMapper.count(qFilter, userId, statusFilter, minScore);
        return new MatchReportPageVO(rows.stream().map(MatchReportVO::of).toList(), nextCursor, total);
    }

    /** 详情：附加复核备注与复核历史。 */
    public MatchReportDetailVO detail(long id) {
        MatchReportRowEntity row = requireReport(id);
        List<MatchReviewEventVO> history = adminMatchMapper.reviewHistory(id, HISTORY_LIMIT).stream()
                .map(event -> MatchReviewEventVO.of(event, objectMapper))
                .toList();
        return MatchReportDetailVO.of(row, history);
    }

    /** 复核/标记：写最终状态并落审计，复核历史由审计还原。 */
    @Transactional
    public MatchReportVO review(long id, String reviewStatus, String note, String ip) {
        AdminContext.requirePermission("match.review");
        String target = validateStatus(reviewStatus);
        if (target == null) {
            throw new BizException(ErrorCode.INVALID_PARAM, "review_status 必填");
        }
        MatchReportRowEntity before = requireReport(id);
        String noteFiltered = blankToNull(note);
        if (adminMatchMapper.updateReview(id, target, before.reviewStatus,
                AdminContext.requireAdminId(), LocalDateTime.now(ZoneOffset.UTC), noteFiltered) == 0) {
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION, "该报告已被其他管理员复核，请刷新后重试");
        }

        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("from", before.reviewStatus);
        meta.put("to", target);
        if (noteFiltered != null) {
            meta.put("note", noteFiltered);
        }
        adminAuditService.log(before.userId, "MATCH_REVIEW", "MATCH_REPORT", id, "SUCCESS", meta, ip);
        return MatchReportVO.of(requireReport(id));
    }

    // ------------------------------------------------------------------

    private MatchReportRowEntity requireReport(long id) {
        MatchReportRowEntity row = adminMatchMapper.findById(id);
        if (row == null) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        return row;
    }

    private String validateStatus(String reviewStatus) {
        String filter = blankToNull(reviewStatus);
        if (filter != null && !REVIEW_STATUSES.contains(filter)) {
            throw new BizException(ErrorCode.INVALID_PARAM, "review_status 非法");
        }
        return filter;
    }

    private int pageSize(Integer limit) {
        int size = limit == null ? DEFAULT_PAGE_SIZE : limit;
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new BizException(ErrorCode.INVALID_PARAM, "limit 必须在 1 到 100 之间");
        }
        return size;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}