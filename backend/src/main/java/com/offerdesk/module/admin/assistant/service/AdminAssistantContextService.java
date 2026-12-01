package com.offerdesk.module.admin.assistant.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.offerdesk.common.api.BizException;
import com.offerdesk.common.api.ErrorCode;
import com.offerdesk.module.admin.assistant.domain.entity.AssistantMatchRowEntity;
import com.offerdesk.module.admin.assistant.mapper.AdminAssistantMapper;
import com.offerdesk.module.admin.assistant.support.AssistantContext;
import com.offerdesk.module.admin.auth.security.AdminContext;
import com.offerdesk.module.admin.auth.security.AdminPermissions;
import com.offerdesk.module.admin.overview.domain.vo.OverviewVO;
import com.offerdesk.module.admin.overview.service.AdminOverviewService;
import com.offerdesk.module.admin.parses.domain.vo.ParseTaskDetailVO;
import com.offerdesk.module.admin.parses.service.AdminParseService;
import com.offerdesk.module.user.account.service.DesensitizeService;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * 构造 AI 助手可用的脱敏上下文。
 *
 * <p>三个入口的边界：</p>
 * <ul>
 *   <li>OVERVIEW：只取运营总览的 KPI、告警、趋势和错误分布；</li>
 *   <li>PARSE：只取解析任务的状态、引擎、置信度、错误类型与最长 120 字脱敏摘要；</li>
 *   <li>MATCH：只取评分元数据、封顶原因、截断后的缺口要求与门槛项；不取用户信息、
 *       简历快照和画像。</li>
 * </ul>
 *
 * <p>即使控制器已经校验 assistant.use，这里仍按上下文再校验底层权限，
 * 避免自定义角色只有 assistant.use 时越权读取解析、匹配或总览数据。</p>
 */
@Service
public class AdminAssistantContextService {

    private static final Logger log = LoggerFactory.getLogger(AdminAssistantContextService.class);
    private static final Set<String> TYPES = Set.of("OVERVIEW", "PARSE", "MATCH");
    private static final int MAX_GAPS = 5;
    private static final int MAX_GATE_ITEMS = 8;

    private final AdminOverviewService adminOverviewService;
    private final AdminParseService adminParseService;
    private final AdminAssistantMapper adminAssistantMapper;
    private final DesensitizeService desensitizeService;
    private final ObjectMapper objectMapper;

    public AdminAssistantContextService(AdminOverviewService adminOverviewService,
            AdminParseService adminParseService, AdminAssistantMapper adminAssistantMapper,
            DesensitizeService desensitizeService, ObjectMapper objectMapper) {
        this.adminOverviewService = adminOverviewService;
        this.adminParseService = adminParseService;
        this.adminAssistantMapper = adminAssistantMapper;
        this.desensitizeService = desensitizeService;
        this.objectMapper = objectMapper;
    }

    public AssistantContext build(String contextType, Long contextId) {
        String type = normalizeType(contextType);
        return switch (type) {
            case "OVERVIEW" -> overviewContext();
            case "PARSE" -> parseContext(requireContextId(contextId, type));
            case "MATCH" -> matchContext(requireContextId(contextId, type));
            default -> throw new BizException(ErrorCode.INVALID_PARAM,
                    "context_type 仅支持 OVERVIEW / PARSE / MATCH");
        };
    }

    // ------------------------------------------------------------------

    private AssistantContext overviewContext() {
        AdminContext.requirePermission(AdminPermissions.USER_READ);
        OverviewVO overview = adminOverviewService.overview(null, null);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("range", "最近 7 天（UTC）");

        OverviewVO.Kpis kpis = overview.kpis();
        Map<String, Object> kpiData = new LinkedHashMap<>();
        kpiData.put("active_users", kpis.activeUsers());
        kpiData.put("new_users", kpis.newUsers());
        kpiData.put("parse_success_rate", kpis.parseSuccessRate());
        kpiData.put("p95_latency_seconds", kpis.p95LatencySeconds());
        kpiData.put("model_cost_cny", kpis.modelCostCny());
        kpiData.put("pending_requests", kpis.pendingRequests());
        data.put("kpis", kpiData);

        List<Map<String, Object>> alerts = new ArrayList<>();
        if (overview.alerts() != null) {
            for (OverviewVO.Alert alert : overview.alerts()) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("level", alert.level());
                item.put("title", clean(alert.title(), 80));
                item.put("detail", clean(alert.detail(), 160));
                alerts.add(item);
            }
        }
        data.put("alerts", alerts);

        List<Map<String, Object>> trend = new ArrayList<>();
        if (overview.parseTrend() != null) {
            for (OverviewVO.TrendPoint point : overview.parseTrend()) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("date", point.date());
                item.put("count", point.count());
                item.put("success_rate", point.successRate());
                trend.add(item);
            }
        }
        data.put("parse_trend", trend);

        List<Map<String, Object>> errors = new ArrayList<>();
        if (overview.errorDistribution() != null) {
            for (OverviewVO.ErrorBucket bucket : overview.errorDistribution()) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("label", clean(bucket.label(), 80));
                item.put("count", bucket.count());
                errors.add(item);
                if (errors.size() >= 8) {
                    break;
                }
            }
        }
        data.put("error_distribution", errors);
        OffsetDateTime generatedAt = overview.generatedAt();
        data.put("generated_at", generatedAt == null ? null : generatedAt.toString());
        return new AssistantContext("OVERVIEW", null, data);
    }

    private AssistantContext parseContext(long id) {
        AdminContext.requirePermission(AdminPermissions.PARSE_READ);
        ParseTaskDetailVO task = adminParseService.detail(id);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("task_id", task.id());
        data.put("job_title", clean(task.jobTitle(), 100));
        data.put("engine", clean(task.engine(), 16));
        data.put("status", clean(task.status(), 16));
        data.put("confidence", task.confidence());
        data.put("latency_ms", task.latencyMs());
        data.put("tokens", task.tokens());
        data.put("error_type", clean(task.errorType(), 64));
        data.put("retry_count", task.retryCount());
        if (task.createdAt() != null) {
            data.put("created_at", task.createdAt().toString());
        }
        data.put("redacted_excerpt", clean(task.redactedExcerpt(), 160));
        return new AssistantContext("PARSE", id, data);
    }

    private AssistantContext matchContext(long id) {
        AdminContext.requirePermission(AdminPermissions.MATCH_READ);
        AssistantMatchRowEntity row = adminAssistantMapper.findMatchContext(id);
        if (row == null) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }

        Map<String, Object> report = new LinkedHashMap<>();
        report.put("report_id", row.id);
        report.put("job_title", clean(row.jobTitle, 100));
        report.put("score", row.score);
        report.put("raw_score", row.rawScore);
        report.put("capped", row.capped);
        report.put("cap_score", row.capScore);
        report.put("cap_reason", clean(row.capReason, 32));
        report.put("cap_reason_text", capReasonText(row.capReason, row.capped));
        report.put("coverage_ratio", row.coverageRatio);
        report.put("gate_score", row.gateScore);
        report.put("evidence_count", row.evidenceCount);
        report.put("engine", clean(row.engine, 16));
        report.put("review_status", clean(row.reviewStatus, 32));
        if (row.createdAt != null) {
            report.put("created_at", row.createdAt.toString());
        }

        GateContext gate = gateContext(row.inputSnapshot);
        Map<String, Object> gateSummary = new LinkedHashMap<>();
        gateSummary.put("total", gate.total());
        gateSummary.put("met", gate.met());
        gateSummary.put("fail", gate.fail());
        gateSummary.put("near", gate.near());
        gateSummary.put("unknown", gate.unknown());

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("report", report);
        data.put("capability_gaps", gapItems(row.gaps));
        data.put("gate_summary", gateSummary);
        data.put("gate_items", gate.issues());
        return new AssistantContext("MATCH", id, data);
    }

    // ------------------------------------------------------------------

    private List<Map<String, Object>> gapItems(String gapsJson) {
        JsonNode root = readTree(gapsJson);
        if (root == null || !root.isArray()) {
            return List.of();
        }
        List<Map<String, Object>> items = new ArrayList<>();
        for (JsonNode node : root) {
            String content = clean(node.path("content").asText(""), 60);
            if (content.isEmpty()) {
                continue;
            }
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("requirement", content);
            item.put("suggestion", clean(node.path("suggestion").asText(""), 80));
            items.add(item);
            if (items.size() >= MAX_GAPS) {
                break;
            }
        }
        return items;
    }

    private GateContext gateContext(String snapshotJson) {
        JsonNode root = readTree(snapshotJson);
        JsonNode items = root == null ? null : root.path("gate_items");
        if (items == null || !items.isArray()) {
            return new GateContext(0, 0, 0, 0, 0, List.of());
        }
        int total = 0;
        int met = 0;
        int fail = 0;
        int near = 0;
        int unknown = 0;
        List<Map<String, Object>> issues = new ArrayList<>();
        for (JsonNode node : items) {
            String judgement = node.path("judgement").asText("").toUpperCase(Locale.ROOT);
            total++;
            switch (judgement) {
                case "MET" -> met++;
                case "FAIL" -> fail++;
                case "NEAR" -> near++;
                default -> unknown++;
            }
            if ("MET".equals(judgement) || issues.size() >= MAX_GATE_ITEMS) {
                continue;
            }
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("type", clean(node.path("type").asText(""), 32));
            item.put("judgement", clean(judgement, 16));
            item.put("note", clean(node.path("note").asText(""), 80));
            issues.add(item);
        }
        return new GateContext(total, met, fail, near, unknown, issues);
    }

    private JsonNode readTree(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readTree(json);
        } catch (JsonProcessingException ex) {
            log.warn("assistant context json ignored: {}", ex.getOriginalMessage());
            return null;
        }
    }

    private String normalizeType(String contextType) {
        if (contextType == null || contextType.isBlank()) {
            throw new BizException(ErrorCode.INVALID_PARAM, "context_type 必填");
        }
        String value = contextType.trim().toUpperCase(Locale.ROOT);
        if (!TYPES.contains(value)) {
            throw new BizException(ErrorCode.INVALID_PARAM,
                    "context_type 仅支持 OVERVIEW / PARSE / MATCH");
        }
        return value;
    }

    private long requireContextId(Long contextId, String type) {
        if (contextId == null || contextId <= 0) {
            throw new BizException(ErrorCode.INVALID_PARAM, type + " 上下文必须提供 context_id");
        }
        return contextId;
    }

    private String capReasonText(String capReason, Boolean capped) {
        if (capReason == null) {
            return null;
        }
        if (!Boolean.TRUE.equals(capped)) {
            // cap_reason 记录的是硬门槛状态；原始分没有超过封顶线时并没有真正封顶。
            return switch (capReason) {
                case "GATE_FAIL", "GATE_NEAR" -> "存在硬门槛预警，但原始分未超过封顶线，未实际封顶";
                default -> "存在门槛预警，但未实际封顶";
            };
        }
        return switch (capReason) {
            case "GATE_FAIL" -> "硬门槛失败，最终分被门槛封顶";
            case "GATE_NEAR" -> "硬门槛接近，最终分被门槛封顶";
            default -> clean(capReason, 64);
        };
    }

    /** 规则摘要二次脱敏并截断；只保留单行，避免模型收到完整原文。 */
    private String clean(String value, int maxChars) {
        if (value == null || value.isBlank()) {
            return "";
        }
        String masked = desensitizeService.mask(value);
        String collapsed = masked.replaceAll("\\s+", " ").trim();
        return collapsed.length() <= maxChars
                ? collapsed
                : collapsed.substring(0, maxChars) + "…";
    }

    private record GateContext(int total, int met, int fail, int near, int unknown,
            List<Map<String, Object>> issues) {
    }
}
