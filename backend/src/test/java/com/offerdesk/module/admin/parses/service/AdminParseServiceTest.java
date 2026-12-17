package com.offerdesk.module.admin.parses.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.offerdesk.common.api.BizException;
import com.offerdesk.module.admin.audit.service.AdminAuditService;
import com.offerdesk.module.admin.auth.security.AdminContext;
import com.offerdesk.module.admin.auth.security.AdminPermissions;
import com.offerdesk.module.admin.parses.domain.entity.ParseLogRowEntity;
import com.offerdesk.module.admin.parses.domain.vo.ParseTaskDetailVO;
import com.offerdesk.module.admin.parses.domain.vo.ParseTaskPageVO;
import com.offerdesk.module.admin.parses.mapper.AdminParseMapper;
import com.offerdesk.module.admin.parses.service.impl.AdminParseServiceImpl;
import com.offerdesk.module.user.account.service.DesensitizeService;
import com.offerdesk.module.user.job.service.JobService;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

@ExtendWith(MockitoExtension.class)
class AdminParseServiceTest {

    @Mock
    private AdminParseMapper mapper;
    @Mock
    private JobService jobService;
    @Mock
    private AdminAuditService auditService;
    @Mock
    private StringRedisTemplate redis;
    @Mock
    private DesensitizeService desensitizeService;
    @Mock
    private ValueOperations<String, String> valueOps;

    private AdminParseServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new AdminParseServiceImpl(mapper, jobService, auditService, redis, desensitizeService);
        AdminContext.set(1L, 2L, "admin@test.local", List.of("SUPER_ADMIN"),
                Set.of(AdminPermissions.PARSE_RETRY, AdminPermissions.PARSE_RULE));
    }

    @AfterEach
    void tearDown() {
        AdminContext.clear();
    }

    @Test
    void listReturnsPageAndNextCursor() {
        ParseLogRowEntity first = row(1L, true, null);
        ParseLogRowEntity second = row(2L, false, "TIMEOUT");
        ParseLogRowEntity third = row(3L, false, "LLM_ERROR");
        when(mapper.list(isNull(), eq(9L), eq("DONE"), eq("LLM"), isNull(), isNull(), eq(3), eq(0)))
                .thenReturn(List.of(first, second, third));
        when(mapper.count(isNull(), eq(9L), eq("DONE"), eq("LLM"))).thenReturn(3L);

        ParseTaskPageVO page = service.list(" ", 9L, "DONE", "LLM", null, 2, null);

        assertEquals(2, page.items().size());
        assertEquals(3L, page.total());
        assertNotNull(page.nextCursor());
        assertEquals("DONE", page.items().get(0).status());
        assertEquals("TIMEOUT", page.items().get(1).status());
    }

    @Test
    void listValidatesFilters() {
        assertThrows(BizException.class, () -> service.list(null, null, "BAD", null, null, 10, null));
        assertThrows(BizException.class, () -> service.list(null, null, null, "AUTO", null, 10, null));
        assertThrows(BizException.class, () -> service.list(null, 0L, null, null, null, 10, null));
    }

    @Test
    void detailMasksExcerpt() {
        ParseLogRowEntity row = row(5L, true, null);
        row.jdExcerpt = "secret jd";
        when(mapper.findById(5L)).thenReturn(row);
        when(desensitizeService.mask("secret jd")).thenReturn("masked jd");

        ParseTaskDetailVO detail = service.detail(5L);

        assertEquals("5", detail.id());
        assertEquals("masked jd", detail.redactedExcerpt());
        verify(desensitizeService).mask("secret jd");
        assertThrows(BizException.class, () -> service.detail(99L));
    }

    @Test
    void retryReparsesFailedTaskAndAudits() {
        ParseLogRowEntity source = row(11L, false, "LLM_ERROR");
        ParseLogRowEntity latest = row(12L, true, null);
        when(mapper.findById(11L)).thenReturn(source);
        when(mapper.findById(12L)).thenReturn(latest);
        when(mapper.findJobId(9L, 3L)).thenReturn(3L);
        when(mapper.findLatestId(9L, 3L)).thenReturn(12L);
        when(redis.opsForValue()).thenReturn(valueOps);
        when(valueOps.setIfAbsent(anyString(), eq("1"), any(Duration.class))).thenReturn(true);
        when(jobService.reparseForAdmin(9L, 3L, "LLM")).thenReturn("SUCCESS");
        when(desensitizeService.mask(any())).thenReturn(null);

        ParseTaskDetailVO detail = service.retry(11L, "1.2.3.4");

        assertEquals("12", detail.id());
        verify(redis).delete("admin:parse:job:3");
        verify(auditService).log(eq(9L), eq("PARSE_RETRY"), eq("JOB"), eq(3L),
                eq("SUCCESS"), anyMap(), eq("1.2.3.4"));
    }

    @Test
    void retryRejectsSuccessfulLogOrMissingJob() {
        ParseLogRowEntity success = row(11L, true, null);
        when(mapper.findById(11L)).thenReturn(success);
        assertThrows(BizException.class, () -> service.retry(11L, "1.2.3.4"));
        verify(jobService, never()).reparseForAdmin(anyLong(), anyLong(), anyString());

        ParseLogRowEntity failed = row(12L, false, "ERR");
        when(mapper.findById(12L)).thenReturn(failed);
        when(mapper.findJobId(9L, 3L)).thenReturn(null);
        assertThrows(BizException.class, () -> service.retry(12L, "1.2.3.4"));
        verify(jobService, never()).reparseForAdmin(anyLong(), anyLong(), anyString());
    }

    @Test
    void retryHandlesLockUnavailableAndRedisFailure() {
        ParseLogRowEntity source = row(11L, false, "ERR");
        when(mapper.findById(11L)).thenReturn(source);
        when(mapper.findJobId(9L, 3L)).thenReturn(3L);
        when(redis.opsForValue()).thenReturn(valueOps);
        when(valueOps.setIfAbsent(anyString(), eq("1"), any(Duration.class))).thenReturn(false);
        assertThrows(BizException.class, () -> service.retry(11L, "1.2.3.4"));

        when(valueOps.setIfAbsent(anyString(), eq("1"), any(Duration.class)))
                .thenThrow(new RedisConnectionFailureException("down"));
        assertThrows(BizException.class, () -> service.retry(11L, "1.2.3.4"));
        verify(jobService, never()).reparseForAdmin(anyLong(), anyLong(), anyString());
    }

    @Test
    void retryIgnoresLockReleaseFailureAndMarksFailedOutcome() {
        ParseLogRowEntity source = row(11L, false, "ERR");
        ParseLogRowEntity latest = row(12L, false, "ERR");
        when(mapper.findById(11L)).thenReturn(source);
        when(mapper.findById(12L)).thenReturn(latest);
        when(mapper.findJobId(9L, 3L)).thenReturn(3L);
        when(mapper.findLatestId(9L, 3L)).thenReturn(12L);
        when(redis.opsForValue()).thenReturn(valueOps);
        when(valueOps.setIfAbsent(anyString(), eq("1"), any(Duration.class))).thenReturn(true);
        when(jobService.reparseForAdmin(9L, 3L, "LLM")).thenReturn("FAILED");
        when(redis.delete("admin:parse:job:3")).thenThrow(new RedisConnectionFailureException("down"));
        when(desensitizeService.mask(any())).thenReturn("");

        ParseTaskDetailVO detail = service.retry(11L, "1.2.3.4");

        assertEquals("12", detail.id());
        verify(auditService).log(eq(9L), eq("PARSE_RETRY"), eq("JOB"), eq(3L),
                eq("FAILED"), anyMap(), eq("1.2.3.4"));
    }

    @Test
    void ruleModeUsesRuleEngineAndAudits() {
        ParseLogRowEntity source = row(11L, true, null);
        ParseLogRowEntity latest = row(12L, true, null);
        when(mapper.findById(11L)).thenReturn(source);
        when(mapper.findById(12L)).thenReturn(latest);
        when(mapper.findJobId(9L, 3L)).thenReturn(3L);
        when(mapper.findLatestId(9L, 3L)).thenReturn(12L);
        when(redis.opsForValue()).thenReturn(valueOps);
        when(valueOps.setIfAbsent(anyString(), eq("1"), any(Duration.class))).thenReturn(true);
        when(jobService.reparseForAdmin(9L, 3L, "RULE")).thenReturn("SUCCESS");
        when(desensitizeService.mask(any())).thenReturn("");

        ParseTaskDetailVO detail = service.ruleMode(11L, "1.2.3.4");

        assertEquals("12", detail.id());
        verify(auditService).log(eq(9L), eq("PARSE_RULE_MODE"), eq("JOB"), eq(3L),
                eq("SUCCESS"), anyMap(), eq("1.2.3.4"));
    }

    @Test
    void latestIdMissingIsNotFound() {
        ParseLogRowEntity source = row(11L, false, "ERR");
        when(mapper.findById(11L)).thenReturn(source);
        when(mapper.findJobId(9L, 3L)).thenReturn(3L);
        when(redis.opsForValue()).thenReturn(valueOps);
        when(valueOps.setIfAbsent(anyString(), eq("1"), any(Duration.class))).thenReturn(true);
        when(jobService.reparseForAdmin(9L, 3L, "LLM")).thenReturn("SUCCESS");
        when(mapper.findLatestId(9L, 3L)).thenReturn(null);

        assertThrows(BizException.class, () -> service.retry(11L, "1.2.3.4"));
    }

    private static ParseLogRowEntity row(long id, boolean success, String errorType) {
        ParseLogRowEntity row = new ParseLogRowEntity();
        row.id = id;
        row.userId = 9L;
        row.userName = "user";
        row.jobId = 3L;
        row.jobTitle = "Java Backend";
        row.engine = "LLM";
        row.success = success;
        row.latencyMs = 1200;
        row.tokensIn = 100;
        row.tokensOut = 50;
        row.costCny = new BigDecimal("0.12");
        row.errorType = errorType;
        row.retryCount = 0;
        row.avgConfidence = new BigDecimal("0.9");
        row.createdAt = LocalDateTime.of(2026, 12, 1, 10, 0);
        return row;
    }
}
