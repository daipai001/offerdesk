package com.offerdesk.module.admin.career.service.impl;

import com.offerdesk.module.admin.career.service.AdminCareerTaskService;

import com.offerdesk.module.admin.career.domain.entity.AdminCareerTaskEntity;
import com.offerdesk.module.admin.career.mapper.AdminCareerMapper;
import com.offerdesk.module.admin.career.mapper.AdminCareerTaskMapper;
import com.offerdesk.module.admin.auth.security.AdminContext;
import com.offerdesk.module.admin.career.domain.vo.CareerTaskVO;
import com.offerdesk.module.user.career.service.CareerMarketService;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Service;
import com.offerdesk.common.api.BizException;
import com.offerdesk.common.api.ErrorCode;
import com.offerdesk.common.util.AdminTime;
import com.offerdesk.common.util.Strings;
import com.offerdesk.module.admin.audit.service.AdminAuditService;
import com.offerdesk.module.admin.career.service.AdminCareerService;

import com.offerdesk.module.admin.auth.security.AdminPermissions;
/**
 * 管理端重建任务：把耗时的全量扫描放到后台线程，接口立即返回任务 id。
 *
 * <p>任务状态落在 admin_career_tasks 表：后端重启后历史任务仍可查询；启动时会把
 * 上一次进程遗留的 RUNNING 任务标记为 FAILED。running_key 唯一键阻止同类型任务并发启动。
 * 执行线程仍是单实例所有权；如果以后多实例部署，应把执行权迁移到消息队列或带租约的任务表。
 */
@Service
public class AdminCareerTaskServiceImpl implements AdminCareerTaskService {

    private static final Logger log = LoggerFactory.getLogger(AdminCareerTaskService.class);
    private static final int FINISHED_RETENTION_DAYS = 7;

    private final ThreadPoolTaskExecutor taskExecutor;
    private final CareerMarketService careerMarketService;
    private final AdminCareerService adminCareerService;
    private final AdminCareerMapper adminCareerMapper;
    private final AdminCareerTaskMapper taskMapper;
    private final AdminAuditService adminAuditService;

    public AdminCareerTaskServiceImpl(
            @Qualifier("adminTaskExecutor") ThreadPoolTaskExecutor taskExecutor,
            CareerMarketService careerMarketService,
            AdminCareerService adminCareerService,
            AdminCareerMapper adminCareerMapper,
            AdminCareerTaskMapper taskMapper,
            AdminAuditService adminAuditService) {
        this.taskExecutor = taskExecutor;
        this.careerMarketService = careerMarketService;
        this.adminCareerService = adminCareerService;
        this.adminCareerMapper = adminCareerMapper;
        this.taskMapper = taskMapper;
        this.adminAuditService = adminAuditService;
    }

    /** 启动恢复：上一个进程留下的 RUNNING 任务不可能继续执行，统一标记失败。 */
    @EventListener(ApplicationReadyEvent.class)
    public void recoverInterruptedTasks() {
        int recovered = taskMapper.failAllRunning("服务重启，任务已中断，请重新执行",
                LocalDateTime.now(ZoneOffset.UTC));
        if (recovered > 0) {
            log.warn("marked {} interrupted admin career tasks as FAILED", recovered);
        }
    }

    public CareerTaskVO startMarketRebuild(String ip) {
        return start("MARKET", ip);
    }

    public CareerTaskVO startExtractionRebuild(String ip) {
        return start("EXTRACTION", ip);
    }

    public CareerTaskVO status(String id) {
        AdminContext.requirePermission(AdminPermissions.CAREER_MANAGE);
        AdminCareerTaskEntity task = id == null ? null : taskMapper.findById(id);
        return task == null ? null : toVO(task);
    }

    private CareerTaskVO start(String type, String ip) {
        AdminContext.requirePermission(AdminPermissions.CAREER_MANAGE);
        long adminId = AdminContext.requireAdminId();
        List<String> roles = AdminContext.currentRoles();
        taskMapper.deleteFinishedBefore(LocalDateTime.now(ZoneOffset.UTC)
                .minusDays(FINISHED_RETENTION_DAYS));
        AdminCareerTaskEntity running = taskMapper.findRunning(type);
        if (running != null) {
            return toVO(running);
        }

        AdminCareerTaskEntity task = new AdminCareerTaskEntity();
        task.id = type.toLowerCase() + "-" + UUID.randomUUID();
        task.type = type;
        task.status = "RUNNING";
        task.total = adminCareerMapper.listParsedJobOwners().size();
        task.processed = 0;
        task.succeeded = 0;
        task.failed = 0;
        task.message = "任务已开始";
        task.adminId = adminId;
        task.runningKey = type;
        task.startedAt = LocalDateTime.now(ZoneOffset.UTC);
        try {
            taskMapper.insert(task);
        } catch (DuplicateKeyException ex) {
            // 并发启动时另一个实例已经抢到 running_key，返回已存在的任务。
            AdminCareerTaskEntity existing = taskMapper.findRunning(type);
            if (existing != null) {
                return toVO(existing);
            }
            throw ex;
        }

        try {
            taskExecutor.execute(() -> run(task, roles, ip));
        } catch (RuntimeException ex) {
            taskMapper.finish(task.id, "FAILED", 0, 0, 0, 0,
                    "后台任务队列繁忙，请稍后重试", LocalDateTime.now(ZoneOffset.UTC));
            throw new com.offerdesk.common.api.BizException(
                    com.offerdesk.common.api.ErrorCode.INTERNAL_ERROR,
                    "后台任务队列繁忙，请稍后重试");
        }
        return toVO(taskMapper.findById(task.id));
    }

    private void run(AdminCareerTaskEntity task, List<String> roles, String ip) {
        AdminContext.set(task.adminId, 0, null, roles, Set.of("career.manage"));
        try {
            if ("MARKET".equals(task.type)) {
                CareerMarketService.RebuildResult result = careerMarketService.rebuildAll(
                        processed -> taskMapper.updateProgress(task.id, processed));
                taskMapper.finish(task.id, "SUCCESS", task.total, task.total, result.ingested(),
                        result.failed(), "回填完成：写入 " + result.ingested() + " 个，跳过 "
                                + result.skipped() + " 个，失败 " + result.failed() + " 个",
                        LocalDateTime.now(ZoneOffset.UTC));
                adminAuditService.log(null, "CAREER_REBUILD", "JOB_CLUSTER", null, "SUCCESS",
                        Map.of("scanned", result.scanned(), "ingested", result.ingested(),
                                "skipped", result.skipped(), "failed", result.failed()), ip);
            } else {
                var result = adminCareerService.runExtractionRebuild(
                        processed -> taskMapper.updateProgress(task.id, processed));
                taskMapper.finish(task.id, "SUCCESS", task.total, task.total, result.succeeded(),
                        result.failed(), "重算完成：成功 " + result.succeeded() + " 个，失败 "
                                + result.failed() + " 个", LocalDateTime.now(ZoneOffset.UTC));
                adminAuditService.log(null, "CAREER_EXTRACTION_REBUILD", "JOB_CAPABILITY", null,
                        "SUCCESS", Map.of("scanned", result.scanned(),
                                "succeeded", result.succeeded(), "failed", result.failed()), ip);
            }
        } catch (RuntimeException ex) {
            // message 列是 VARCHAR(255)，异常消息可能来自 SQL/连接池且远超长度；截断后再写，
            // 否则 finish 自身失败会让任务永远停在 RUNNING，阻塞同类型任务。
            String message = ex.getMessage() == null ? "任务失败" : Strings.truncateEllipsis(ex.getMessage(), 240);
            taskMapper.finish(task.id, "FAILED", task.total, task.processed, 0, 0, message,
                    LocalDateTime.now(ZoneOffset.UTC));
            boolean market = "MARKET".equals(task.type);
            adminAuditService.log(null, market ? "CAREER_REBUILD" : "CAREER_EXTRACTION_REBUILD",
                    market ? "JOB_CLUSTER" : "JOB_CAPABILITY", null, "FAILED",
                    Map.of("type", task.type, "error", ex.getClass().getSimpleName()), ip);
        } finally {
            AdminContext.clear();
        }
    }

    private static CareerTaskVO toVO(AdminCareerTaskEntity task) {
        return new CareerTaskVO(task.id, task.type, task.status,
                task.total == null ? 0 : task.total,
                task.processed == null ? 0 : task.processed,
                task.succeeded == null ? 0 : task.succeeded,
                task.failed == null ? 0 : task.failed,
                task.message == null ? "" : task.message,
                AdminTime.toOffset(task.startedAt),
                AdminTime.toOffset(task.finishedAt));
    }
}
