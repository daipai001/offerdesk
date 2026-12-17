package com.offerdesk.module.admin.matches.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.offerdesk.common.api.BizException;
import com.offerdesk.module.admin.audit.domain.entity.AuditLogEntity;
import com.offerdesk.module.admin.audit.service.AdminAuditService;
import com.offerdesk.module.admin.auth.security.AdminContext;
import com.offerdesk.module.admin.auth.security.AdminPermissions;
import com.offerdesk.module.admin.matches.domain.entity.MatchReportRowEntity;
import com.offerdesk.module.admin.matches.domain.vo.MatchReportDetailVO;
import com.offerdesk.module.admin.matches.domain.vo.MatchReportPageVO;
import com.offerdesk.module.admin.matches.domain.vo.MatchReportVO;
import com.offerdesk.module.admin.matches.mapper.AdminMatchMapper;
import com.offerdesk.module.admin.matches.service.impl.AdminMatchServiceImpl;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class AdminMatchServiceTest {

    @Mock
    private AdminMatchMapper mapper;
    @Mock
    private AdminAuditService auditService;

    private AdminMatchServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new AdminMatchServiceImpl(mapper, auditService, new ObjectMapper());
        AdminContext.set(1L, 2L, "admin@test.local", List.of("SUPER_ADMIN"),
                Set.of(AdminPermissions.MATCH_REVIEW, AdminPermissions.MATCH_READ));
    }

    @AfterEach
    void tearDown() {
        AdminContext.clear();
    }

    @Test
    void listMapsReportsAndBuildsNextCursor() {
        MatchReportRowEntity first = report(1L, "PENDING");
        MatchReportRowEntity second = report(2L, null);
        when(mapper.list(isNull(), eq(9L), eq("PENDING"), eq(60), isNull(), isNull(), eq(3), eq(0)))
                .thenReturn(List.of(first, second, report(3L, "REVIEWED")));
        when(mapper.count(isNull(), eq(9L), eq("PENDING"), eq(60))).thenReturn(3L);

        MatchReportPageVO page = service.list(" ", 9L, "PENDING", 60, null, 2, null);

        assertEquals(2, page.items().size());
        assertEquals(3L, page.total());
        assertEquals("1", page.items().get(0).id());
        assertEquals("Java Backend", page.items().get(0).jobTitle());
        assertEquals("9", page.items().get(0).userId());
        assertEquals(0, page.items().get(1).score());
        assertEquals("岗位已删除", page.items().get(1).jobTitle());
        assertEquals(0, page.items().get(1).evidenceCount());
        assertThrows(BizException.class,
                () -> service.list(null, null, "BAD", null, null, 10, null));
        assertThrows(BizException.class,
                () -> service.list(null, null, null, 101, null, 10, null));
        assertThrows(BizException.class,
                () -> service.list(null, 0L, null, null, null, 10, null));
    }

    @Test
    void detailIncludesReviewHistory() {
        MatchReportRowEntity row = report(7L, "REVIEWED");
        row.reviewNote = "ok";
        row.reviewedBy = "admin@test.local";
        AuditLogEntity event = new AuditLogEntity();
        event.id = 3L;
        event.adminId = 1L;
        event.adminRole = "SUPER_ADMIN";
        event.actorType = "ADMIN";
        event.actorEmail = "admin@test.local";
        event.result = "SUCCESS";
        event.meta = "{\"from\":\"PENDING\",\"to\":\"REVIEWED\",\"note\":\"ok\"}";
        event.createdAt = LocalDateTime.of(2026, 12, 1, 10, 0);
        when(mapper.findById(7L)).thenReturn(row);
        when(mapper.reviewHistory(7L, 20)).thenReturn(List.of(event));

        MatchReportDetailVO detail = service.detail(7L);

        assertEquals("7", detail.id());
        assertEquals("ok", detail.reviewNote());
        assertEquals(1, detail.reviewHistory().size());
        assertEquals("PENDING", detail.reviewHistory().get(0).fromStatus());
        assertEquals("REVIEWED", detail.reviewHistory().get(0).toStatus());
        assertEquals("ok", detail.reviewHistory().get(0).note());
        assertEquals("admin@test.local", detail.reviewHistory().get(0).actor());
    }

    @Test
    void detailRejectsMissingReport() {
        when(mapper.findById(99L)).thenReturn(null);

        assertThrows(BizException.class, () -> service.detail(99L));
    }

    @Test
    void reviewUpdatesStatusAndWritesAudit() {
        MatchReportRowEntity before = report(7L, "PENDING");
        MatchReportRowEntity after = report(7L, "FLAGGED");
        when(mapper.findById(7L)).thenReturn(before, after);
        when(mapper.updateReview(eq(7L), eq("FLAGGED"), eq("PENDING"), eq(1L),
                any(LocalDateTime.class), eq("note"))).thenReturn(1);

        MatchReportVO result = service.review(7L, "FLAGGED", " note ", "1.2.3.4");

        assertEquals("FLAGGED", result.reviewStatus());
        verify(auditService).log(eq(9L), eq("MATCH_REVIEW"), eq("MATCH_REPORT"), eq(7L),
                eq("SUCCESS"), anyMap(), eq("1.2.3.4"));
    }

    @Test
    void reviewRejectsInvalidOrStaleTransition() {
        assertThrows(BizException.class, () -> service.review(7L, " ", null, "1.2.3.4"));
        assertThrows(BizException.class, () -> service.review(7L, "BAD", null, "1.2.3.4"));

        MatchReportRowEntity before = report(7L, "PENDING");
        when(mapper.findById(7L)).thenReturn(before);
        when(mapper.updateReview(eq(7L), eq("REVIEWED"), eq("PENDING"), eq(1L),
                any(LocalDateTime.class), isNull())).thenReturn(0);
        assertThrows(BizException.class, () -> service.review(7L, "REVIEWED", null, "1.2.3.4"));
    }

    private static MatchReportRowEntity report(long id, String reviewStatus) {
        MatchReportRowEntity row = new MatchReportRowEntity();
        row.id = id;
        row.userId = 9L;
        row.userName = "user";
        row.jobId = 3L;
        row.jobTitle = id == 2L ? null : "Java Backend";
        row.score = id == 2L ? null : 88;
        row.reviewStatus = reviewStatus;
        row.createdAt = LocalDateTime.of(2026, 12, 1, 10, 0);
        return row;
    }
}
