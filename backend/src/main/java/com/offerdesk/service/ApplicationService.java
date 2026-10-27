package com.offerdesk.service;

import com.offerdesk.entity.ApplicationEntity;
import com.offerdesk.entity.ApplicationEventEntity;
import com.offerdesk.entity.InterviewEntity;
import com.offerdesk.entity.MatchReportEntity;
import com.offerdesk.entity.NewApplicationEntity;
import com.offerdesk.entity.ResumeVersionEntity;
import com.offerdesk.entity.ReviewEntity;
import com.offerdesk.mapper.ApplicationMapper;
import com.offerdesk.mapper.InterviewMapper;
import com.offerdesk.mapper.MatchReportMapper;
import com.offerdesk.mapper.ResumeMapper;
import com.offerdesk.mapper.ReviewMapper;
import com.offerdesk.vo.StatusCountVO;
import com.offerdesk.common.api.BizException;
import com.offerdesk.common.api.ErrorCode;
import com.offerdesk.common.paging.CursorCodec;
import com.offerdesk.common.web.RequestContext;
import com.offerdesk.vo.ApplicationDetailResponse;
import com.offerdesk.vo.ApplicationEventVO;
import com.offerdesk.vo.ApplicationEventListResponse;
import com.offerdesk.vo.ApplicationListResponse;
import com.offerdesk.dto.ApplicationStatusUpdateRequest;
import com.offerdesk.dto.ApplicationWithdrawRequest;
import com.offerdesk.vo.ApplicationStatusUpdateResponse;
import com.offerdesk.vo.ApplicationSummary;
import com.offerdesk.vo.InterviewVO;
import com.offerdesk.vo.ReviewVO;
import com.offerdesk.dto.CreateApplicationRequest;
import com.offerdesk.mapper.JobMapper;
import com.offerdesk.entity.JobEntity;
import com.offerdesk.vo.JobSummary;
import com.offerdesk.mapper.TaskMapper;
import com.offerdesk.entity.TaskEntity;
import com.offerdesk.vo.TaskSummary;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
/**
 * 投递台账服务：创建投递、状态机流转、事件追加与沉默任务维护。
 */
@Service
public class ApplicationService {

    private static final int DEFAULT_PAGE_SIZE = 20;
    private static final int MAX_PAGE_SIZE = 100;
    private static final Set<String> STATUSES = Set.of(
            "APPLIED", "VIEWED", "ASSESSMENT", "TECH1", "TECH2", "HR", "OFFER",
            "ACCEPTED", "DECLINED", "REJECTED", "WITHDRAWN", "NO_RESPONSE");
    private static final Set<String> CHANNELS = Set.of("BOSS", "OFFICIAL", "REFERRAL", "GROUP", "OTHER");
    private static final Set<String> WITHDRAWABLE = Set.of(
            "APPLIED", "VIEWED", "ASSESSMENT", "TECH1", "TECH2", "HR", "NO_RESPONSE");

    /**
     * 与需求文档表 3-2 一致的状态机。未列出的流转一律拒绝。
     */
    private static final Map<String, Set<String>> TRANSITIONS = Map.of(
            "APPLIED", Set.of("VIEWED", "ASSESSMENT", "TECH1", "NO_RESPONSE", "REJECTED", "WITHDRAWN"),
            "VIEWED", Set.of("ASSESSMENT", "TECH1", "NO_RESPONSE", "REJECTED", "WITHDRAWN"),
            "ASSESSMENT", Set.of("TECH1", "REJECTED", "WITHDRAWN"),
            "TECH1", Set.of("TECH2", "REJECTED", "WITHDRAWN"),
            "TECH2", Set.of("HR", "REJECTED", "WITHDRAWN"),
            "HR", Set.of("OFFER", "REJECTED", "WITHDRAWN"),
            "OFFER", Set.of("ACCEPTED", "DECLINED"),
            "NO_RESPONSE", Set.of("APPLIED", "WITHDRAWN"));

    /**
     * 只用于把可流转状态排成稳定的展示顺序；是否允许流转仍由 TRANSITIONS 判定。
     */
    private static final List<String> STATUS_DISPLAY_ORDER = List.of(
            "APPLIED", "VIEWED", "ASSESSMENT", "TECH1", "TECH2", "HR", "OFFER",
            "ACCEPTED", "DECLINED", "REJECTED", "WITHDRAWN", "NO_RESPONSE");

    private final ApplicationMapper applicationMapper;
    private final TaskMapper taskMapper;
    private final TaskService taskService;
    private final JobMapper jobMapper;
    private final MatchReportMapper matchReportMapper;
    private final ResumeMapper resumeMapper;
    private final InterviewMapper interviewMapper;
    private final ReviewMapper reviewMapper;
    private final ReminderService reminderService;

    public ApplicationService(ApplicationMapper applicationMapper, TaskMapper taskMapper,
            TaskService taskService, JobMapper jobMapper, MatchReportMapper matchReportMapper,
            ResumeMapper resumeMapper, InterviewMapper interviewMapper, ReviewMapper reviewMapper,
            ReminderService reminderService) {
        this.applicationMapper = applicationMapper;
        this.taskMapper = taskMapper;
        this.taskService = taskService;
        this.jobMapper = jobMapper;
        this.matchReportMapper = matchReportMapper;
        this.resumeMapper = resumeMapper;
        this.interviewMapper = interviewMapper;
        this.reviewMapper = reviewMapper;
        this.reminderService = reminderService;
    }

    /**
     * 投递台账列表：支持状态集合、岗位族、逾期、关键词筛选和游标分页。
     * counts 单独按用户全量统计，不随筛选条件变化。
     */
    public ApplicationListResponse list(String status, String jobFamily, Boolean overdue, String q,
            Integer limit, String cursor) {
        long userId = RequestContext.requireUserId();
        List<String> statuses = parseStatuses(status);
        String query = blankToNull(q);
        String family = blankToNull(jobFamily);
        int pageSize = limit == null ? DEFAULT_PAGE_SIZE : limit;
        if (pageSize < 1 || pageSize > MAX_PAGE_SIZE) {
            throw new BizException(ErrorCode.INVALID_PARAM, "limit 必须在 1 到 100 之间");
        }

        CursorCodec.Cursor decoded = CursorCodec.decode(cursor);
        LocalDateTime cursorAppliedAt = null;
        Long cursorId = null;
        if (decoded != null) {
            try {
                cursorAppliedAt = LocalDateTime.parse(decoded.createdAt());
            } catch (DateTimeParseException ex) {
                throw new BizException(ErrorCode.INVALID_PARAM, "cursor 非法");
            }
            cursorId = decoded.id();
        }

        List<ApplicationEntity> rows = applicationMapper.list(userId, statuses, family, overdue, query,
                LocalDateTime.now(ZoneOffset.UTC), cursorAppliedAt, cursorId, pageSize + 1);
        boolean hasMore = rows.size() > pageSize;
        if (hasMore) {
            rows = new ArrayList<>(rows.subList(0, pageSize));
        }
        String nextCursor = null;
        if (hasMore && !rows.isEmpty()) {
            ApplicationEntity last = rows.get(rows.size() - 1);
            nextCursor = CursorCodec.encode(last.appliedAt.toString(), last.id);
        }

        Map<Long, TaskSummary> nextTasks = nextTasks(userId, rows);
        LocalDate today = taskService.today();
        List<ApplicationSummary> items = rows.stream()
                .map(row -> toSummary(row, nextTasks.get(row.id), today))
                .toList();

        Map<String, Long> counts = new LinkedHashMap<>();
        for (StatusCountVO row : applicationMapper.counts(userId)) {
            counts.put(row.status, row.total);
        }
        return new ApplicationListResponse(items, nextCursor, counts);
    }

    /**
     * 记录投递：创建投递、写入 CREATED 事件、把岗位标记为 APPLIED，
     * 并生成 7 天沉默跟进任务。
     */
    @Transactional
    public ApplicationSummary create(CreateApplicationRequest request) {
        long userId = RequestContext.requireUserId();
        long jobId = parseId(request.jobId(), "job_id");
        String channel = normalizeChannel(request.applicationChannel());

        JobEntity job = jobMapper.findById(userId, jobId);
        if (job == null) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        if (applicationMapper.findIdByJob(userId, jobId) != null) {
            throw new BizException(ErrorCode.DUPLICATE_RESOURCE, "该岗位已有投递");
        }

        LocalDateTime appliedAt = request.appliedAt() == null
                ? LocalDateTime.now(ZoneOffset.UTC)
                : request.appliedAt().withOffsetSameInstant(ZoneOffset.UTC).toLocalDateTime();

        NewApplicationEntity application = new NewApplicationEntity();
        application.userId = userId;
        application.jobId = jobId;
        application.applicationChannel = channel;
        application.appliedAt = appliedAt;

        // 分数和简历版本只从报告复制；没有报告时简历版本只作为兜底。
        MatchReportEntity report = resolveReport(userId, jobId, request.reportId());
        application.reportId = report == null ? null : report.id;
        application.matchScore = report == null ? null : report.score;
        application.resumeVersionId = report != null ? report.resumeVersionId
                : resolveResumeVersionId(userId, request.resumeVersionId());

        try {
            applicationMapper.insert(application);
        } catch (DuplicateKeyException ex) {
            throw new BizException(ErrorCode.DUPLICATE_RESOURCE, "该岗位已有投递");
        }

        applicationMapper.insertEvent(application.id, userId, 1, "CREATED", null, "APPLIED",
                "USER", null, appliedAt);
        jobMapper.markApplied(userId, jobId);
        // 记录投递后，该岗位的截止提醒已经完成，避免任务中心继续出现。
        taskMapper.completePendingByJob(userId, jobId, "DEADLINE", appliedAt);

        // 沉默提醒按用户当前设置生成；关闭时只创建投递，不排提醒。
        int silentDays = reminderService.get().silentDays();
        if (silentDays > 0) {
            LocalDateTime planAt = appliedAt.plusDays(silentDays);
            String idempotencyKey = userId + ":APPLICATION:" + application.id + ":SILENT_7D:"
                    + planAt.atOffset(ZoneOffset.UTC).atZoneSameInstant(TaskService.USER_ZONE).toLocalDate();
            taskMapper.insertSilenceTask(userId, application.id, jobId, planAt, idempotencyKey);
        }

        return summary(userId, application.id);
    }

    /**
     * 投递详情：投递卡片、关联岗位、最近事件和后端计算的可推进状态。
     */
    public ApplicationDetailResponse detail(long id) {
        long userId = RequestContext.requireUserId();
        ApplicationEntity row = applicationMapper.findById(userId, id);
        if (row == null) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }

        ApplicationSummary summary = toSummary(row, nextTasks(userId, List.of(row)).get(row.id),
                taskService.today());
        JobEntity job = jobMapper.findById(userId, row.jobId);
        List<ApplicationEventVO> events = loadEvents(userId, id);
        ApplicationEventVO latest = events.isEmpty() ? null : events.get(events.size() - 1);
        List<InterviewVO> interviews = interviewMapper.listByApplication(userId, id).stream()
                .map(this::toInterview).toList();
        List<ReviewVO> reviews = reviewMapper.listByApplication(userId, id).stream()
                .map(this::toReview).toList();
        return new ApplicationDetailResponse(summary, job == null ? null : toJobSummary(job),
                interviews, reviews, latest, orderedTransitions(row.currentStatus));
    }

    /**
     * 返回当前状态允许推进到的状态，顺序稳定，供前端直接渲染操作菜单。
     */
    private List<String> orderedTransitions(String status) {
        Set<String> allowed = TRANSITIONS.getOrDefault(status, Set.of());
        return STATUS_DISPLAY_ORDER.stream().filter(allowed::contains).toList();
    }

    /**
     * 投递时间线：按 seq 正序返回全部事件。
     */
    public ApplicationEventListResponse events(long id) {
        long userId = RequestContext.requireUserId();
        if (applicationMapper.findById(userId, id) == null) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        return new ApplicationEventListResponse(loadEvents(userId, id));
    }

    /**
     * 推进状态：校验状态机与乐观锁版本，写入事件后同步取消不再需要的沉默任务。
     */
    @Transactional
    public ApplicationStatusUpdateResponse updateStatus(long id, ApplicationStatusUpdateRequest request) {
        long userId = RequestContext.requireUserId();
        String toStatus = request.toStatus() == null ? "" : request.toStatus().trim().toUpperCase(Locale.ROOT);
        if (!STATUSES.contains(toStatus)) {
            throw new BizException(ErrorCode.INVALID_PARAM, "to_status 非法");
        }

        ApplicationEntity application = applicationMapper.findById(userId, id);
        if (application == null) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        if (request.version() == null || request.version().intValue() != application.version) {
            throw new BizException(ErrorCode.VERSION_CONFLICT);
        }

        String fromStatus = application.currentStatus;
        Set<String> allowed = TRANSITIONS.getOrDefault(fromStatus, Set.of());
        if (!allowed.contains(toStatus)) {
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION,
                    "不允许从 " + fromStatus + " 流转到 " + toStatus);
        }

        LocalDateTime occurredAt = LocalDateTime.now(ZoneOffset.UTC);
        int updated = applicationMapper.updateStatus(userId, id, fromStatus, toStatus,
                application.version, occurredAt);
        if (updated == 0) {
            throw new BizException(ErrorCode.VERSION_CONFLICT);
        }

        String note = blankToNull(request.note());
        int seq = applicationMapper.maxSeq(userId, id) + 1;
        applicationMapper.insertEvent(id, userId, seq, "STATUS_CHANGE", fromStatus, toStatus,
                "USER", note, occurredAt);
        if ("WITHDRAWN".equals(toStatus)) {
            applicationMapper.cancelPendingByApplication(userId, id);
        } else {
            applicationMapper.cancelSilenceTask(userId, id);
        }

        List<ApplicationEventEntity> events = applicationMapper.listEvents(userId, id);
        ApplicationEventVO event = events.isEmpty() ? null : toEvent(events.get(events.size() - 1));
        return new ApplicationStatusUpdateResponse(Long.toString(id), toStatus, application.version + 1, event);
    }

    /**
     * 撤销投递：进入 WITHDRAWN，记录撤销原因，并取消该投递下全部待办。
     * 已进入 Offer / 已结束的投递不允许撤销。
     */
    @Transactional
    public ApplicationStatusUpdateResponse withdraw(long id, ApplicationWithdrawRequest request) {
        long userId = RequestContext.requireUserId();
        ApplicationEntity application = applicationMapper.findById(userId, id);
        if (application == null) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        if (request.version() == null || !request.version().equals(application.version)) {
            throw new BizException(ErrorCode.VERSION_CONFLICT);
        }
        if (!WITHDRAWABLE.contains(application.currentStatus)) {
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION, "当前状态不能撤销投递");
        }

        String fromStatus = application.currentStatus;
        String reason = blankToNull(request.reason());
        String note = blankToNull(request.note());
        LocalDateTime occurredAt = LocalDateTime.now(ZoneOffset.UTC);
        if (applicationMapper.withdraw(userId, id, fromStatus, application.version, reason, occurredAt) == 0) {
            throw new BizException(ErrorCode.VERSION_CONFLICT);
        }

        int seq = applicationMapper.maxSeq(userId, id) + 1;
        String eventNote = note == null ? reason : note;
        applicationMapper.insertEvent(id, userId, seq, "WITHDRAWN", fromStatus, "WITHDRAWN",
                "USER", eventNote, occurredAt);
        applicationMapper.cancelPendingByApplication(userId, id);

        List<ApplicationEventEntity> events = applicationMapper.listEvents(userId, id);
        ApplicationEventVO event = events.isEmpty() ? null : toEvent(events.get(events.size() - 1));
        return new ApplicationStatusUpdateResponse(Long.toString(id), "WITHDRAWN",
                application.version + 1, event);
    }

    /**
     * 放弃岗位前撤销该岗位仍在进行中的投递，保留历史事件供追溯。
     * 供岗位决策使用；调用方通常处于同一事务中。
     */
    @Transactional
    public void withdrawForJob(long jobId, String reason, String note) {
        long userId = RequestContext.requireUserId();
        Long applicationId = applicationMapper.findIdByJob(userId, jobId);
        if (applicationId == null) {
            return;
        }
        ApplicationEntity application = applicationMapper.findById(userId, applicationId);
        if (application == null || "WITHDRAWN".equals(application.currentStatus)) {
            return;
        }
        withdraw(applicationId, new ApplicationWithdrawRequest(application.version, reason, note));
    }

    private ApplicationSummary summary(long userId, long id) {
        ApplicationEntity row = applicationMapper.findById(userId, id);
        if (row == null) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        return toSummary(row, nextTasks(userId, List.of(row)).get(id), taskService.today());
    }

    private List<ApplicationEventVO> loadEvents(long userId, long applicationId) {
        return applicationMapper.listEvents(userId, applicationId).stream().map(this::toEvent).toList();
    }

    private Map<Long, TaskSummary> nextTasks(long userId, List<ApplicationEntity> rows) {
        if (rows.isEmpty()) {
            return Map.of();
        }
        List<Long> ids = rows.stream().map(row -> row.id).toList();
        Map<Long, TaskSummary> result = new HashMap<>();
        LocalDate today = taskService.today();
        for (TaskEntity task : taskMapper.listPendingByApplicationIds(userId, ids)) {
            result.putIfAbsent(task.applicationId, taskService.toSummary(task, today));
        }
        return result;
    }

    private ApplicationSummary toSummary(ApplicationEntity row, TaskSummary nextTask, LocalDate today) {
        LocalDate changedDate = row.statusChangedAt == null ? null
                : row.statusChangedAt.atOffset(ZoneOffset.UTC)
                        .atZoneSameInstant(TaskService.USER_ZONE).toLocalDate();
        int daysSinceChange = changedDate == null ? 0
                : (int) Math.max(0, ChronoUnit.DAYS.between(changedDate, today));
        return new ApplicationSummary(
                Long.toString(row.id),
                Long.toString(row.jobId),
                row.applicationChannel,
                row.company,
                row.title,
                row.city,
                daysSinceChange,
                nextTask,
                row.currentStatus,
                toOffsetDateTime(row.appliedAt),
                row.matchScore,
                row.reportId == null ? null : Long.toString(row.reportId),
                row.version == null ? 1 : row.version);
    }

    private JobSummary toJobSummary(JobEntity job) {
        return new JobSummary(
                Long.toString(job.id),
                job.company,
                job.title,
                job.city,
                job.salaryRange,
                job.parseStatus,
                job.decision,
                job.matchScore,
                job.applicationId == null ? null : Long.toString(job.applicationId),
                job.updatedAt);
    }

    private InterviewVO toInterview(InterviewEntity row) {
        return new InterviewVO(
                Long.toString(row.id),
                Long.toString(row.applicationId),
                row.round,
                row.seq == null ? 1 : row.seq,
                toOffsetDateTime(row.scheduledAt),
                toOffsetDateTime(row.completedAt),
                row.result,
                row.note);
    }

    private ReviewVO toReview(ReviewEntity row) {
        return new ReviewVO(
                Long.toString(row.id),
                Long.toString(row.applicationId),
                row.round,
                row.rawText,
                null,
                toOffsetDateTime(row.createdAt));
    }

    private ApplicationEventVO toEvent(ApplicationEventEntity row) {
        return new ApplicationEventVO(
                Long.toString(row.id),
                row.seq == null ? 0 : row.seq,
                row.eventType,
                row.fromStatus,
                row.toStatus,
                row.actor,
                row.note,
                toOffsetDateTime(row.occurredAt));
    }

    private List<String> parseStatuses(String status) {
        if (status == null || status.isBlank()) {
            return List.of();
        }
        List<String> result = new ArrayList<>();
        for (String part : status.split(",")) {
            String value = part.trim().toUpperCase(Locale.ROOT);
            if (value.isEmpty()) {
                continue;
            }
            if (!STATUSES.contains(value)) {
                throw new BizException(ErrorCode.INVALID_PARAM, "status 非法：" + value);
            }
            result.add(value);
        }
        return result;
    }

    /**
     * 指定 report_id 时校验报告归属与岗位；未指定时使用该岗位最新报告。
     */
    private MatchReportEntity resolveReport(long userId, long jobId, String reportId) {
        if (reportId != null && !reportId.isBlank()) {
            long id = parseId(reportId, "report_id");
            MatchReportEntity report = matchReportMapper.findById(userId, id);
            if (report == null) {
                throw new BizException(ErrorCode.NOT_FOUND, "匹配报告不存在");
            }
            if (report.jobId == null || report.jobId.longValue() != jobId) {
                throw new BizException(ErrorCode.INVALID_PARAM, "报告与岗位不匹配");
            }
            return report;
        }
        return matchReportMapper.findLatestByJob(userId, jobId);
    }

    private Long resolveResumeVersionId(long userId, String resumeVersionId) {
        if (resumeVersionId == null || resumeVersionId.isBlank()) {
            return null;
        }
        long id = parseId(resumeVersionId, "resume_version_id");
        ResumeVersionEntity version = resumeMapper.findVersion(userId, id);
        if (version == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "简历版本不存在");
        }
        return version.id;
    }

    private long parseId(String value, String field) {
        try {
            long id = Long.parseLong(value.trim());
            if (id <= 0) {
                throw new NumberFormatException();
            }
            return id;
        } catch (RuntimeException ex) {
            throw new BizException(ErrorCode.INVALID_PARAM, field + " 非法");
        }
    }

    private String normalizeChannel(String channel) {
        if (channel == null || channel.isBlank()) {
            return "OTHER";
        }
        String value = channel.trim().toUpperCase(Locale.ROOT);
        if (!CHANNELS.contains(value)) {
            throw new BizException(ErrorCode.INVALID_PARAM, "application_channel 非法");
        }
        return value;
    }

    private OffsetDateTime toOffsetDateTime(LocalDateTime utc) {
        return utc == null ? null
                : utc.atOffset(ZoneOffset.UTC).atZoneSameInstant(TaskService.USER_ZONE).toOffsetDateTime();
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
