package com.offerdesk.module.admin.audit.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.offerdesk.common.api.BizException;
import com.offerdesk.module.admin.audit.domain.entity.AuditLogEntity;
import com.offerdesk.module.admin.audit.domain.vo.AuditLogPageVO;
import com.offerdesk.module.admin.audit.domain.vo.AuditLogVO;
import com.offerdesk.module.admin.audit.domain.vo.CsvFile;
import com.offerdesk.module.admin.audit.mapper.AdminAuditQueryMapper;
import com.offerdesk.module.admin.audit.service.impl.AdminAuditQueryServiceImpl;
import com.offerdesk.module.admin.auth.security.AdminContext;
import com.offerdesk.module.admin.auth.security.AdminPermissions;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class AdminAuditQueryServiceTest {

    @Mock
    private AdminAuditQueryMapper mapper;
    @Mock
    private AdminAuditService auditService;

    private AdminAuditQueryServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new AdminAuditQueryServiceImpl(mapper, auditService, new ObjectMapper());
        AdminContext.set(1L, 2L, "admin@test.local", List.of("SUPER_ADMIN"),
                Set.of(AdminPermissions.AUDIT_EXPORT, AdminPermissions.AUDIT_READ));
    }

    @AfterEach
    void tearDown() {
        AdminContext.clear();
    }

    @Test
    void listMapsRowsActorsResourcesAndMeta() {
        LocalDateTime from = LocalDateTime.of(2026, 12, 1, 0, 0);
        LocalDateTime to = LocalDateTime.of(2026, 12, 4, 0, 0);
        AuditLogEntity withEmail = row(1L, "LOGIN", createdAt(5));
        withEmail.actorEmail = "admin@test.local";
        withEmail.resourceId = 7L;
        withEmail.meta = "{\"k\":\"v\"}";
        AuditLogEntity adminFallback = row(2L, "UPDATE", createdAt(4));
        adminFallback.adminId = 5L;
        adminFallback.meta = "not-json";
        AuditLogEntity deletedAdmin = row(3L, "DELETE", createdAt(3));
        deletedAdmin.adminId = null;
        deletedAdmin.actorType = "ADMIN";
        deletedAdmin.resourceId = null;
        AuditLogEntity userActor = row(4L, "EXPORT", createdAt(2));
        userActor.adminId = null;
        userActor.actorType = "USER";
        userActor.userId = 9L;
        userActor.meta = null;

        when(mapper.list(eq("login"), eq("LOGIN"), eq("SUCCESS"), eq(from), eq(to),
                isNull(), isNull(), eq(11), eq(0)))
                .thenReturn(List.of(withEmail, adminFallback, deletedAdmin, userActor));
        when(mapper.count("login", "LOGIN", "SUCCESS", from, to)).thenReturn(4L);

        AuditLogPageVO page = service.list(" login ", "LOGIN", "SUCCESS",
                "2026-12-01", "2026-12-03", null, 10, null);

        assertEquals(4, page.items().size());
        assertEquals(4L, page.total());
        assertNull(page.nextCursor());
        AuditLogVO first = page.items().get(0);
        assertEquals("admin@test.local", first.actor());
        assertEquals("JOB:7", first.resource());
        assertEquals(Map.of("k", "v"), first.meta());
        assertEquals("ADMIN:5", page.items().get(1).actor());
        assertNull(page.items().get(1).meta());
        assertTrue(page.items().get(2).actor().startsWith("ADMIN"));
        assertEquals("JOB", page.items().get(2).resource());
        assertEquals("USER:9", page.items().get(3).actor());
    }

    @Test
    void listProducesNextCursorWhenMoreRowsExist() {
        List<AuditLogEntity> rows = List.of(
                row(5L, "A", createdAt(3)),
                row(4L, "B", createdAt(2)),
                row(3L, "C", createdAt(1)));

        when(mapper.list(isNull(), isNull(), isNull(), isNull(), isNull(),
                isNull(), isNull(), eq(3), eq(0))).thenReturn(rows);
        when(mapper.count(isNull(), isNull(), isNull(), isNull(), isNull())).thenReturn(10L);

        AuditLogPageVO page = service.list(null, null, null, null, null, null, 2, null);

        assertEquals(2, page.items().size());
        assertEquals(10L, page.total());
        assertNotNull(page.nextCursor());
        verify(mapper).list(isNull(), isNull(), isNull(), isNull(), isNull(),
                isNull(), isNull(), eq(3), eq(0));
    }

    @Test
    void listWithOffsetClearsCursorAndPassesOffset() {
        when(mapper.list(isNull(), isNull(), isNull(), isNull(), isNull(),
                isNull(), isNull(), eq(6), eq(5))).thenReturn(List.of());
        when(mapper.count(isNull(), isNull(), isNull(), isNull(), isNull())).thenReturn(0L);

        AuditLogPageVO page = service.list("  ", null, " ", null, null, null, 5, 5);

        assertEquals(0, page.items().size());
        verify(mapper).list(isNull(), isNull(), isNull(), isNull(), isNull(),
                isNull(), isNull(), eq(6), eq(5));
    }

    @Test
    void listValidatesFilters() {
        assertThrows(BizException.class,
                () -> service.list(null, null, "UNKNOWN", null, null, null, 10, null));
        assertThrows(BizException.class,
                () -> service.list(null, null, null, "bad-date", null, null, 10, null));
        assertThrows(BizException.class,
                () -> service.list(null, null, null, null, "bad-date", null, 10, null));
    }

    @Test
    void detailReturnsRowOrNotFound() {
        AuditLogEntity row = row(1L, "LOGIN", createdAt(1));
        row.meta = "{\"k\":1}";
        when(mapper.findById(1L)).thenReturn(row);
        when(mapper.findById(2L)).thenReturn(null);

        AuditLogVO vo = service.detail(1L);

        assertEquals("1", vo.id());
        assertEquals("LOGIN", vo.action());
        assertEquals(1, vo.meta().get("k"));
        assertThrows(BizException.class, () -> service.detail(2L));
    }

    @Test
    void exportCsvWritesBomRowsAndAuditLog() {
        AuditLogEntity row = row(7L, "AUDIT_EXPORT", createdAt(1));
        row.actorEmail = "admin@test.local";
        row.resourceType = "AUDIT";
        row.resourceId = null;
        row.requestId = "req-1";
        row.ip = "127.0.0.1";
        row.meta = "{\"rows\":1}";
        when(mapper.listForExport(eq("login"), eq("AUDIT_EXPORT"), eq("SUCCESS"), any(), any(), eq(5000)))
                .thenReturn(List.of(row));

        CsvFile file = service.exportCsv("login", "AUDIT_EXPORT", "SUCCESS",
                "2026-12-01", "2026-12-03", "127.0.0.1");

        assertTrue(file.fileName().startsWith("audit-"));
        assertTrue(file.fileName().endsWith(".csv"));
        String csv = new String(file.content(), StandardCharsets.UTF_8);
        assertTrue(csv.startsWith("\uFEFFid,at_utc,actor,role,action,resource,user_id,request_id,ip,result,meta\r\n"));
        assertTrue(csv.contains("admin@test.local"));
        assertTrue(csv.contains("AUDIT_EXPORT"));
        assertTrue(csv.contains("req-1"));
        ArgumentCaptor<Map<String, Object>> meta = argumentMapCaptor();
        verify(auditService).log(isNull(), eq("AUDIT_EXPORT"), eq("AUDIT"), isNull(),
                eq("SUCCESS"), meta.capture(), eq("127.0.0.1"));
        assertEquals(1, meta.getValue().get("rows"));
        assertEquals("login", meta.getValue().get("q"));
        assertEquals("AUDIT_EXPORT", meta.getValue().get("action"));
        assertEquals("SUCCESS", meta.getValue().get("result"));
        assertEquals("2026-12-01", meta.getValue().get("from"));
        assertEquals("2026-12-03", meta.getValue().get("to"));
    }

    @Test
    void exportRequiresPermissionAndValidation() {
        AdminContext.set(1L, 2L, "admin@test.local", List.of("VIEWER"),
                Set.of(AdminPermissions.AUDIT_READ));
        assertThrows(BizException.class,
                () -> service.exportCsv(null, null, null, null, null, "127.0.0.1"));

        AdminContext.set(1L, 2L, "admin@test.local", List.of("SUPER_ADMIN"),
                Set.of(AdminPermissions.AUDIT_EXPORT));
        assertThrows(BizException.class,
                () -> service.exportCsv(null, null, "BAD", null, null, "127.0.0.1"));
        assertThrows(BizException.class,
                () -> service.exportCsv(null, null, null, "bad", null, "127.0.0.1"));
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static ArgumentCaptor<Map<String, Object>> argumentMapCaptor() {
        return (ArgumentCaptor) ArgumentCaptor.forClass(Map.class);
    }

    private static LocalDateTime createdAt(int day) {
        return LocalDateTime.of(2026, 12, day, 10, 0);
    }

    private static AuditLogEntity row(long id, String action, LocalDateTime createdAt) {
        AuditLogEntity row = new AuditLogEntity();
        row.id = id;
        row.userId = 9L;
        row.adminId = 1L;
        row.adminRole = "SUPER_ADMIN";
        row.actorType = "ADMIN";
        row.action = action;
        row.resourceType = "JOB";
        row.resourceId = 3L;
        row.requestId = "req";
        row.ip = "10.0.0.1";
        row.result = "SUCCESS";
        row.createdAt = createdAt;
        return row;
    }
}
