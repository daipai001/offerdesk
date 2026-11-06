package com.offerdesk.admin.service;

import com.offerdesk.admin.mapper.AdminCareerMapper;
import com.offerdesk.admin.security.AdminContext;
import com.offerdesk.admin.vo.CareerTaskVO;
import com.offerdesk.user.service.CareerMarketService;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Service;

/**
 * 管理端重建任务：把耗时的全量扫描放到后台线程，接口立即返回任务 id。
 *
 * <p>状态保存在内存中，适用于当前单实例部署；如果以后多实例部署，需要把任务表落到数据库
 * 或改为消息队列。任务状态只保留最近一小时，避免内存无限增长。
 */
@Service
public class AdminCareerTaskService {

    private static final int MAX_FINISHED_AGE_MINUTES = 60;

    private final ThreadPoolTaskExecutor taskExecutor;
    private final CareerMarketService careerMarketService;
    private final AdminCareerService adminCareerService;
    private final AdminCareerMapper adminCareerMapper;
    private final AdminAuditService adminAuditService;
    private final ConcurrentHashMap<String, Task> tasks = new ConcurrentHashMap<>();
    private final AtomicLong sequence = new AtomicLong();
    private final Object startLock = new Object();

    public AdminCareerTaskService(
            @Qualifier("adminTaskExecutor") ThreadPoolTaskExecutor taskExecutor,
            CareerMarketService careerMarketService,
            AdminCareerService adminCareerService,
            AdminCareerMapper adminCareerMapper,
            AdminAuditService adminAuditService) {
        this.taskExecutor = taskExecutor;
        this.careerMarketService = careerMarketService;
        this.adminCareerService = adminCareerService;
        this.adminCareerMapper = adminCareerMapper;
        this.adminAuditService = adminAuditService;
    }

    public CareerTaskVO startMarketRebuild(String ip) {
        return start("MARKET", ip);
    }

    public CareerTaskVO startExtractionRebuild(String ip) {
        return start("EXTRACTION", ip);
    }

    public CareerTaskVO status(String id) {
        AdminContext.requirePermission("career.manage");
        Task task = id == null ? null : tasks.get(id);
        if (task == null) {
            return null;
        }
        return task.toVO();
    }

    private CareerTaskVO start(String type, String ip) {
        AdminContext.requirePermission("career.manage");
        long adminId = AdminContext.requireAdminId();
        List<String> roles = AdminContext.currentRoles();
        synchronized (startLock) {
            cleanupFinished();
            for (Task existing : tasks.values()) {
                if (existing.type.equals(type) && existing.isRunning()) {
                    return existing.toVO();
                }
            }
            String id = type.toLowerCase() + "-" + sequence.incrementAndGet();
            Task task = new Task(id, type);
            tasks.put(id, task);
            try {
                taskExecutor.execute(() -> run(task, adminId, roles, ip));
            } catch (RuntimeException ex) {
                tasks.remove(id);
                throw new com.offerdesk.common.api.BizException(
                        com.offerdesk.common.api.ErrorCode.INTERNAL_ERROR,
                        "后台任务队列繁忙，请稍后重试");
            }
            return task.toVO();
        }
    }

    private void run(Task task, long adminId, List<String> roles, String ip) {
        // 异步线程没有请求上下文；显式恢复操作者，保证完成审计仍能追溯到人。
        AdminContext.set(adminId, 0, null, roles, Set.of("career.manage"));
        try {
            task.total(adminCareerMapper.listParsedJobOwners().size());
            if ("MARKET".equals(task.type)) {
                CareerMarketService.RebuildResult result = careerMarketService.rebuildAll(
                        processed -> task.processed(processed));
                task.complete(result.scanned(), result.scanned(), result.ingested(), result.failed(),
                        "回填完成：写入 " + result.ingested() + " 个，跳过 " + result.skipped()
                                + " 个，失败 " + result.failed() + " 个");
                adminAuditService.log(null, "CAREER_REBUILD", "JOB_CLUSTER", null, "SUCCESS",
                        Map.of("scanned", result.scanned(), "ingested", result.ingested(),
                                "skipped", result.skipped(), "failed", result.failed()), ip);
            } else {
                var result = adminCareerService.runExtractionRebuild(processed -> task.processed(processed));
                task.complete(result.scanned(), result.scanned(), result.succeeded(), result.failed(),
                        "重算完成：成功 " + result.succeeded() + " 个，失败 " + result.failed() + " 个");
                adminAuditService.log(null, "CAREER_EXTRACTION_REBUILD", "JOB_CAPABILITY", null,
                        "SUCCESS", Map.of("scanned", result.scanned(),
                                "succeeded", result.succeeded(), "failed", result.failed()), ip);
            }
        } catch (RuntimeException ex) {
            task.fail(ex.getMessage() == null ? "任务失败" : ex.getMessage());
            boolean market = "MARKET".equals(task.type);
            adminAuditService.log(null, market ? "CAREER_REBUILD" : "CAREER_EXTRACTION_REBUILD",
                    market ? "JOB_CLUSTER" : "JOB_CAPABILITY", null, "FAILED",
                    Map.of("type", task.type, "error", ex.getClass().getSimpleName()), ip);
        } finally {
            AdminContext.clear();
        }
    }

    private void cleanupFinished() {
        OffsetDateTime cutoff = OffsetDateTime.now(ZoneOffset.UTC).minusMinutes(MAX_FINISHED_AGE_MINUTES);
        tasks.entrySet().removeIf(entry -> {
            Task task = entry.getValue();
            OffsetDateTime finishedAt = task.finishedAt;
            return finishedAt != null && finishedAt.isBefore(cutoff);
        });
    }

    private static final class Task {
        private final String id;
        private final String type;
        private final OffsetDateTime startedAt = OffsetDateTime.now(ZoneOffset.UTC);
        private volatile String status = "RUNNING";
        private volatile int total;
        private volatile int processed;
        private volatile int succeeded;
        private volatile int failed;
        private volatile String message = "任务已开始";
        private volatile OffsetDateTime finishedAt;

        private Task(String id, String type) {
            this.id = id;
            this.type = type;
        }

        private boolean isRunning() {
            return "RUNNING".equals(status);
        }

        private synchronized void total(int value) {
            if (value > total) {
                total = value;
            }
        }

        private synchronized void processed(int value) {
            if (value > processed) {
                processed = value;
            }
        }

        private synchronized void complete(int total, int processed, int succeeded, int failed,
                String message) {
            this.total = total;
            this.processed = processed;
            this.succeeded = succeeded;
            this.failed = failed;
            this.message = message;
            this.status = "SUCCESS";
            this.finishedAt = OffsetDateTime.now(ZoneOffset.UTC);
        }

        private synchronized void fail(String message) {
            this.message = message;
            this.status = "FAILED";
            this.finishedAt = OffsetDateTime.now(ZoneOffset.UTC);
        }

        private synchronized CareerTaskVO toVO() {
            return new CareerTaskVO(id, type, status, total, processed, succeeded, failed,
                    message, startedAt, finishedAt);
        }
    }
}
