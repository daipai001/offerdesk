package com.offerdesk.admin.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.offerdesk.admin.entity.AuditLogEntity;
import com.offerdesk.admin.mapper.AdminAuditQueryMapper;
import com.offerdesk.admin.security.AdminContext;
import com.offerdesk.admin.vo.AuditLogPageVO;
import com.offerdesk.admin.vo.AuditLogVO;
import com.offerdesk.common.api.BizException;
import com.offerdesk.common.api.ErrorCode;
import com.offerdesk.common.paging.CursorCodec;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;

/**
 * 管理端审计日志查询与 CSV 导出。
 *
 * <p>三条约定：
 * <ol>
 *   <li>审计是只读账本：本服务没有任何 UPDATE/DELETE；</li>
 *   <li>导出本身也要留痕（AUDIT_EXPORT），否则「谁把审计导走了」无从追查；</li>
 *   <li>筛选日期按 UTC 解释 —— 数据库存的是 UTC 墙上时间（会话时区 +00:00），
 *       前端展示时再按本地时区渲染日期时间。</li>
 * </ol>
 */
@Service
public class AdminAuditQueryService {

    private static final int DEFAULT_PAGE_SIZE = 20;
    private static final int MAX_PAGE_SIZE = 100;
    /** 单次导出行数上限：审计量大时分批导出，避免一次拉全表。 */
    private static final int MAX_EXPORT_ROWS = 5000;
    private static final Set<String> RESULTS = Set.of("SUCCESS", "DENIED", "FAILED");
    private static final DateTimeFormatter CSV_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final AdminAuditQueryMapper adminAuditQueryMapper;
    private final AdminAuditService adminAuditService;
    private final ObjectMapper objectMapper;

    public AdminAuditQueryService(AdminAuditQueryMapper adminAuditQueryMapper,
            AdminAuditService adminAuditService, ObjectMapper objectMapper) {
        this.adminAuditQueryMapper = adminAuditQueryMapper;
        this.adminAuditService = adminAuditService;
        this.objectMapper = objectMapper;
    }

    /** 审计列表：q/action/result/日期筛选 + created_at 倒序游标分页。 */
    public AuditLogPageVO list(String q, String action, String result, String from, String to,
            String cursor, Integer limit, Integer offset) {
        String resultFilter = validateResult(result);
        int pageSize = pageSize(limit);
        LocalDateTime fromTime = parseFrom(from);
        LocalDateTime toTime = parseToExclusive(to);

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

        String qFilter = blankToNull(q);
        String actionFilter = blankToNull(action);
        int pageOffset = offset == null || offset < 0 ? 0 : offset;
        if (offset != null) {
            cursorCreatedAt = null;
            cursorId = null;
        }
        List<AuditLogEntity> rows = adminAuditQueryMapper.list(qFilter, actionFilter, resultFilter,
                fromTime, toTime, cursorCreatedAt, cursorId, pageSize + 1, pageOffset);
        boolean hasMore = rows.size() > pageSize;
        if (hasMore) {
            rows = rows.subList(0, pageSize);
        }
        String nextCursor = null;
        if (hasMore && !rows.isEmpty()) {
            AuditLogEntity last = rows.get(rows.size() - 1);
            nextCursor = CursorCodec.encode(last.createdAt.toString(), last.id);
        }
        long total = adminAuditQueryMapper.count(qFilter, actionFilter, resultFilter, fromTime, toTime);
        List<AuditLogVO> items = rows.stream()
                .map(row -> AuditLogVO.of(row, objectMapper))
                .toList();
        return new AuditLogPageVO(items, nextCursor, total);
    }

    /** 审计详情：按 id 逐字段返回，页面用来查看 meta 原文。 */
    public AuditLogVO detail(long id) {
        AuditLogEntity row = adminAuditQueryMapper.findById(id);
        if (row == null) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        return AuditLogVO.of(row, objectMapper);
    }

    /** 导出 CSV（带 UTF-8 BOM，Excel 直接打开不乱码），并把导出动作写进审计。 */
    public CsvFile exportCsv(String q, String action, String result, String from, String to, String ip) {
        AdminContext.requirePermission("audit.export");
        String resultFilter = validateResult(result);
        LocalDateTime fromTime = parseFrom(from);
        LocalDateTime toTime = parseToExclusive(to);
        String qFilter = blankToNull(q);
        String actionFilter = blankToNull(action);

        List<AuditLogEntity> rows = adminAuditQueryMapper.listForExport(qFilter, actionFilter, resultFilter,
                fromTime, toTime, MAX_EXPORT_ROWS);
        byte[] content = buildCsv(rows);

        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("rows", rows.size());
        if (qFilter != null) {
            meta.put("q", qFilter);
        }
        if (actionFilter != null) {
            meta.put("action", actionFilter);
        }
        if (resultFilter != null) {
            meta.put("result", resultFilter);
        }
        if (fromTime != null) {
            meta.put("from", fromTime.toLocalDate().toString());
        }
        if (toTime != null) {
            meta.put("to", toTime.toLocalDate().minusDays(1).toString());
        }
        adminAuditService.log(null, "AUDIT_EXPORT", "AUDIT", null, "SUCCESS", meta, ip);

        String fileName = "audit-" + LocalDate.now(ZoneOffset.UTC).toString() + ".csv";
        return new CsvFile(fileName, content);
    }

    // ------------------------------------------------------------------

    private byte[] buildCsv(List<AuditLogEntity> rows) {
        StringBuilder csv = new StringBuilder(256 + rows.size() * 160);
        csv.append('\uFEFF');
        csv.append("id,at_utc,actor,role,action,resource,user_id,request_id,ip,result,meta\r\n");
        for (AuditLogEntity row : rows) {
            csv.append(csvCell(Long.toString(row.id))).append(',')
                    .append(csvCell(row.createdAt == null ? "" : row.createdAt.format(CSV_TIME))).append(',')
                    .append(csvCell(AuditLogVO.actorOf(row))).append(',')
                    .append(csvCell(row.adminRole)).append(',')
                    .append(csvCell(row.action)).append(',')
                    .append(csvCell(AuditLogVO.resourceOf(row))).append(',')
                    .append(csvCell(row.userId == null ? "" : Long.toString(row.userId))).append(',')
                    .append(csvCell(row.requestId)).append(',')
                    .append(csvCell(row.ip)).append(',')
                    .append(csvCell(row.result)).append(',')
                    .append(csvCell(row.meta)).append("\r\n");
        }
        return csv.toString().getBytes(StandardCharsets.UTF_8);
    }

    /**
     * 含逗号/引号/换行的字段一律加引号，内部引号翻倍（RFC 4180）。
     * 以 = + - @ 或制表符开头的值前面补一个单引号，防止 Excel 把审计数据当公式执行（CSV 注入）。
     */
    private static String csvCell(String value) {
        String text = value == null ? "" : value;
        if (!text.isEmpty() && "=+-@\t\r".indexOf(text.charAt(0)) >= 0) {
            text = "'" + text;
        }
        if (text.contains(",") || text.contains("\"") || text.contains("\n") || text.contains("\r")) {
            return "\"" + text.replace("\"", "\"\"") + "\"";
        }
        return text;
    }

    private String validateResult(String result) {
        String filter = blankToNull(result);
        if (filter != null && !RESULTS.contains(filter)) {
            throw new BizException(ErrorCode.INVALID_PARAM, "result 非法");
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

    private LocalDateTime parseFrom(String from) {
        String value = blankToNull(from);
        if (value == null) {
            return null;
        }
        try {
            return LocalDate.parse(value).atStartOfDay();
        } catch (DateTimeParseException ex) {
            throw new BizException(ErrorCode.INVALID_PARAM, "from 日期格式应为 yyyy-MM-dd");
        }
    }

    /** to 按「次日零点」做成开区间，保证当天 23:59 的记录也能查到。 */
    private LocalDateTime parseToExclusive(String to) {
        String value = blankToNull(to);
        if (value == null) {
            return null;
        }
        try {
            return LocalDate.parse(value).plusDays(1).atStartOfDay();
        } catch (DateTimeParseException ex) {
            throw new BizException(ErrorCode.INVALID_PARAM, "to 日期格式应为 yyyy-MM-dd");
        }
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    /** CSV 文件出参：文件名 + 内容，由控制器拼响应头。 */
    public record CsvFile(String fileName, byte[] content) {
    }
}