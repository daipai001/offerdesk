package com.offerdesk.module.admin.rules.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.offerdesk.common.api.BizException;
import com.offerdesk.module.admin.audit.service.AdminAuditService;
import com.offerdesk.module.admin.auth.security.AdminContext;
import com.offerdesk.module.admin.rules.domain.dto.RuleDraftCreateRequest;
import com.offerdesk.module.admin.rules.domain.dto.RuleDraftUpdateRequest;
import com.offerdesk.module.admin.rules.domain.entity.RuleVersionRowEntity;
import com.offerdesk.module.admin.rules.domain.vo.RuleVersionPageVO;
import com.offerdesk.module.admin.rules.mapper.AdminRuleMapper;
import com.offerdesk.module.admin.rules.service.impl.AdminRuleServiceImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminRuleServiceTest {

    @Mock
    private AdminRuleMapper adminRuleMapper;
    @Mock
    private AdminAuditService adminAuditService;

    private AdminRuleServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new AdminRuleServiceImpl(adminRuleMapper, adminAuditService,
                new ObjectMapper());
        AdminContext.set(1L, 2L, "admin@test.local", List.of("SUPER_ADMIN"),
                Set.of("rule.read", "rule.write", "rule.publish", "rule.rollback"));
    }

    @AfterEach
    void tearDown() {
        AdminContext.clear();
    }

    @Test
    void listReturnsVersionsOfRequestedType() {
        when(adminRuleMapper.listByType("JOB_FAMILY"))
                .thenReturn(List.of(row(1L, "JOB_FAMILY", "DRAFT")));

        RuleVersionPageVO page = service.list("JOB_FAMILY");

        assertEquals(1, page.items().size());
        assertEquals(1, page.total());
    }

    @Test
    void listRejectsUnknownType() {
        assertThrows(BizException.class, () -> service.list("UNKNOWN"));
    }

    @Test
    void detailRejectsMissingVersion() {
        when(adminRuleMapper.findById(9L)).thenReturn(null);

        assertThrows(BizException.class, () -> service.detail(9L));
    }

    @Test
    void createDraftRejectsUnknownTypeBeforeWrite() {
        assertThrows(BizException.class, () -> service.createDraft(
                new RuleDraftCreateRequest("UNKNOWN", "v1", null, Map.of()), "127.0.0.1"));
    }

    @Test
    void updateDraftRejectsPublishedVersion() {
        when(adminRuleMapper.findById(9L)).thenReturn(row(9L, "JOB_FAMILY", "PUBLISHED"));

        assertThrows(BizException.class, () -> service.updateDraft(9L,
                new RuleDraftUpdateRequest(null, Map.of()), "127.0.0.1"));
    }

    @Test
    void publishRejectsArchivedVersion() {
        RuleVersionRowEntity row = row(9L, "JOB_FAMILY", "ARCHIVED");
        when(adminRuleMapper.findById(9L)).thenReturn(row);

        assertThrows(BizException.class, () -> service.publish(9L, "127.0.0.1"));
    }

    @Test
    void rollbackRejectsDraftVersion() {
        when(adminRuleMapper.findById(9L)).thenReturn(row(9L, "JOB_FAMILY", "DRAFT"));

        assertThrows(BizException.class, () -> service.rollback(9L, "127.0.0.1"));
    }

    private static RuleVersionRowEntity row(long id, String type, String status) {
        RuleVersionRowEntity row = new RuleVersionRowEntity();
        row.id = id;
        row.ruleType = type;
        row.version = "v1";
        row.versionNo = 1;
        row.status = status;
        row.ruleCount = 0;
        row.snapshot = "{\"schema_version\":2,\"rules\":[]}";
        return row;
    }
}
