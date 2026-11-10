package com.offerdesk.module.admin.parses.service.impl;

import com.offerdesk.module.admin.parses.service.AdminParseService;

import com.offerdesk.module.admin.parses.domain.entity.ParseLogRowEntity;
import com.offerdesk.module.admin.parses.mapper.AdminParseMapper;
import com.offerdesk.module.admin.auth.security.AdminContext;
import com.offerdesk.module.admin.parses.domain.vo.ParseTaskDetailVO;
import com.offerdesk.module.admin.parses.domain.vo.ParseTaskPageVO;
import com.offerdesk.module.admin.parses.domain.vo.ParseTaskVO;
import com.offerdesk.common.api.BizException;
import com.offerdesk.common.api.ErrorCode;
import com.offerdesk.common.paging.CursorCodec;
import com.offerdesk.module.user.job.service.JobService;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import com.offerdesk.module.admin.audit.service.AdminAuditService;

/**
 * 管理端解析任务：列表、脱敏详情、重试、切换规则模式。
 *
 * <p>三条关键约定：
 * <ol>
 *   <li>重试与切规则模式直接复用小程序端的解析逻辑（JobService.reparseForAdmin），
 *       解析结果与用户端完全一致，不做第二套实现；</li>
 *   <li>解析可能调用外部模型（最长约 45 秒），因此这里刻意不包事务 ——
 *       在事务里等模型会把数据库连接占满。解析完成后单独写审计；</li>
 *   <li>同一岗位同一时刻只允许一个解析在跑：解析是同步阻塞的，连点两次「重试」
 *       会并发调用两次模型，既重复计费，结果也会互相覆盖。</li>
 * </ol>
 */
@Service
public class AdminParseServiceImpl implements AdminParseService {

    private static final int DEFAULT_PAGE_SIZE = 20;
    private static final int MAX_PAGE_SIZE = 100;
    private static final Set<String> STATUSES = Set.of("RUNNING", "DONE", "FAILED", "TIMEOUT");
    private static final Set<String> ENGINES = Set.of("LLM", "RULE");
    /** 岗位级解析锁：覆盖模型最长 45 秒走完再留一段余量。 */
    private static final String PARSE_LOCK_PREFIX = "admin:parse:job:";
    private static final Duration PARSE_LOCK_TTL = Duration.ofSeconds(120);

    private final AdminParseMapper adminParseMapper;
    private final JobService jobService;
    private final AdminAuditService adminAuditService;
    private final StringRedisTemplate redis;

    public AdminParseServiceImpl(AdminParseMapper adminParseMapper, JobService jobService,
            AdminAuditService adminAuditService, StringRedisTemplate redis) {
        this.adminParseMapper = adminParseMapper;
        this.jobService = jobService;
        this.adminAuditService = adminAuditService;
        this.redis = redis;
    }

    /** 解析任务列表：q/用户 ID/状态/引擎筛选 + created_at 倒序游标分页。 */
    public ParseTaskPageVO list(String q, Long userId, String status, String engine, String cursor,
            Integer limit, Integer offset) {
        String statusFilter = validateStatus(status);
        String engineFilter = validateEngine(engine);
        int pageSize = pageSize(limit);
        String qFilter = blankToNull(q);
        if (userId != null && userId <= 0) {
            throw new BizException(ErrorCode.INVALID_PARAM, "user_id 非法");
        }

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

        List<ParseLogRowEntity> rows = adminParseMapper.list(qFilter, userId, statusFilter, engineFilter,
                cursorCreatedAt, cursorId, pageSize + 1, offset == null || offset < 0 ? 0 : offset);
        boolean hasMore = rows.size() > pageSize;
        if (hasMore) {
            rows = rows.subList(0, pageSize);
        }
        String nextCursor = null;
        if (hasMore && !rows.isEmpty()) {
            ParseLogRowEntity last = rows.get(rows.size() - 1);
            nextCursor = CursorCodec.encode(last.createdAt.toString(), last.id);
        }
        long total = adminParseMapper.count(qFilter, userId, statusFilter, engineFilter);
        return new ParseTaskPageVO(rows.stream().map(ParseTaskVO::of).toList(), nextCursor, total);
    }

    /** 解析任务详情：附带解析任务 ID、脱敏摘要与 request_id，用于排查问题。 */
    public ParseTaskDetailVO detail(long id) {
        return ParseTaskDetailVO.of(requireLog(id));
    }

    /** 重试：只有失败/超时的解析可以重试，重新走一次同样的引擎。 */
    public ParseTaskDetailVO retry(long logId, String ip) {
        AdminContext.requirePermission("parse.retry");
        ParseLogRowEntity source = requireLog(logId);
        if (Boolean.TRUE.equals(source.success)) {
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION, "只有失败或超时的解析可以重试");
        }
        requireJob(source);
        String engine = ParseTaskVO.engineOf(source);
        String outcome = withJobParseLock(source.jobId,
                () -> jobService.reparseForAdmin(source.userId, source.jobId, engine));
        adminAuditService.log(source.userId, "PARSE_RETRY", "JOB", source.jobId,
                "FAILED".equals(outcome) ? "FAILED" : "SUCCESS",
                Map.of("log_id", source.id, "engine", engine), ip);
        return detail(requireLatestId(source));
    }

    /** 切换规则模式：固定用 RULE 引擎重新解析，不调用外部模型。 */
    public ParseTaskDetailVO ruleMode(long logId, String ip) {
        AdminContext.requirePermission("parse.rule");
        ParseLogRowEntity source = requireLog(logId);
        requireJob(source);
        String outcome = withJobParseLock(source.jobId,
                () -> jobService.reparseForAdmin(source.userId, source.jobId, "RULE"));
        adminAuditService.log(source.userId, "PARSE_RULE_MODE", "JOB", source.jobId,
                "FAILED".equals(outcome) ? "FAILED" : "SUCCESS", Map.of("log_id", source.id), ip);
        return detail(requireLatestId(source));
    }

    // ------------------------------------------------------------------

    /**
     * 岗位级解析互斥：解析是同步阻塞的，同一岗位连点两次会并发调两次模型，
     * 既重复计费，两次结果也会互相覆盖。锁在 finally 里释放，
     * 释放失败最多让锁多活一个 TTL，不影响本次结果。
     */
    private <T> T withJobParseLock(long jobId, Supplier<T> action) {
        String key = PARSE_LOCK_PREFIX + jobId;
        Boolean locked;
        try {
            locked = redis.opsForValue().setIfAbsent(key, "1", PARSE_LOCK_TTL);
        } catch (DataAccessException ex) {
            throw new BizException(ErrorCode.SERVICE_UNAVAILABLE, "解析锁不可用，请稍后重试");
        }
        if (!Boolean.TRUE.equals(locked)) {
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION, "该岗位正在解析中，请稍后再试");
        }
        try {
            return action.get();
        } finally {
            try {
                redis.delete(key);
            } catch (DataAccessException ex) {
                // 忽略：TTL 到期会自动释放
            }
        }
    }

    private ParseLogRowEntity requireLog(long id) {
        ParseLogRowEntity row = adminParseMapper.findById(id);
        if (row == null) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        return row;
    }

    /** 重新解析后返回最新一条日志；理论上必然存在，缺失按 404 处理。 */
    private long requireLatestId(ParseLogRowEntity source) {
        Long latest = adminParseMapper.findLatestId(source.userId, source.jobId);
        if (latest == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "解析任务不存在");
        }
        return latest;
    }

    private void requireJob(ParseLogRowEntity source) {
        if (source.userId == null || source.jobId == null
                || adminParseMapper.findJobId(source.userId, source.jobId) == null) {
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION, "岗位已删除，无法重新解析");
        }
    }

    private String validateStatus(String status) {
        String filter = blankToNull(status);
        if (filter != null && !STATUSES.contains(filter)) {
            throw new BizException(ErrorCode.INVALID_PARAM, "status 非法");
        }
        return filter;
    }

    private String validateEngine(String engine) {
        String filter = blankToNull(engine);
        if (filter != null && !ENGINES.contains(filter)) {
            throw new BizException(ErrorCode.INVALID_PARAM, "engine 非法");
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