package com.offerdesk.module.admin.assistant.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.offerdesk.common.api.BizException;
import com.offerdesk.common.api.ErrorCode;
import com.offerdesk.module.admin.assistant.domain.entity.AssistantMatchRowEntity;
import com.offerdesk.module.admin.assistant.mapper.AdminAssistantMapper;
import com.offerdesk.module.admin.assistant.support.AssistantContext;
import com.offerdesk.module.admin.auth.security.AdminContext;
import com.offerdesk.module.admin.overview.domain.vo.OverviewVO;
import com.offerdesk.module.admin.overview.service.AdminOverviewService;
import com.offerdesk.module.admin.parses.domain.vo.ParseTaskDetailVO;
import com.offerdesk.module.admin.parses.service.AdminParseService;
import com.offerdesk.module.user.account.mapper.UserMapper;
import com.offerdesk.module.user.account.service.DesensitizeService;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

/**
 * 上下文边界：模型只能看到评分元数据和脱敏摘要，用户身份、画像和原始快照不能出库。
 */
@ExtendWith(MockitoExtension.class)
class AdminAssistantContextServiceTest {

    @Mock
    private AdminOverviewService adminOverviewService;
    @Mock
    private AdminParseService adminParseService;
    @Mock
    private AdminAssistantMapper adminAssistantMapper;
    @Mock
    private UserMapper userMapper;

    private final ObjectMapper objectMapper = new ObjectMapper()
            .setPropertyNamingStrategy(PropertyNamingStrategies.SNAKE_CASE);
    private AdminAssistantContextService service;

    @BeforeEach
    void setUp() {
        service = new AdminAssistantContextService(adminOverviewService, adminParseService,
                adminAssistantMapper, new DesensitizeService(userMapper), objectMapper);
        AdminContext.set(1L, 1L, "ops@test.local", List.of("OPS_ADMIN"),
                Set.of("assistant.use", "user.read", "parse.read", "match.read"));
    }

    @AfterEach
    void tearDown() {
        AdminContext.clear();
    }

    @Test
    void matchContextDropsProfileAndMasksPii() throws Exception {
        AssistantMatchRowEntity row = new AssistantMatchRowEntity();
        row.id = 9L;
        row.jobTitle = "后端开发 13800138000";
        row.score = 62;
        row.rawScore = 88;
        row.capped = true;
        row.capScore = 75;
        row.capReason = "GATE_NEAR";
        row.coverageRatio = new BigDecimal("0.7200");
        row.gateScore = new BigDecimal("0.8100");
        row.evidenceCount = 4;
        row.engine = "RULE";
        row.reviewStatus = "PENDING";
        row.createdAt = java.time.LocalDateTime.now();
        row.gaps = """
                [{"requirement_id":"1","content":"熟悉 Java，联系 alice@example.com",
                  "suggestion":"补充项目证据 13800138000"}]
                """;
        row.inputSnapshot = """
                {"profile":{"phone":"13800138000","highest_degree":"BACHELOR",
                            "target_cities":["广州"],"expected_salary":"20-30K"},
                 "gate_items":[
                   {"type":"学历","judgement":"NEAR","note":"本科要求，当前大专 13800138000"},
                   {"type":"经验","judgement":"MET","note":"3 年"}
                 ]}
                """;
        when(adminAssistantMapper.findMatchContext(9L)).thenReturn(row);

        AssistantContext context = service.build("MATCH", 9L);
        String json = objectMapper.writeValueAsString(context.data());

        assertEquals("MATCH", context.type());
        assertEquals(9L, context.id());
        assertTrue(json.contains("GATE_NEAR"));
        assertTrue(json.contains("学历"));
        assertTrue(json.contains("NEAR"));
        assertFalse(json.contains("13800138000"));
        assertFalse(json.contains("alice@example.com"));
        assertFalse(json.contains("\"profile\""));
        assertFalse(json.contains("highest_degree"));
        assertFalse(json.contains("BACHELOR"));
        assertFalse(json.contains("本科"));
        assertFalse(json.contains("大专"));
        assertFalse(json.contains("广州"));
        assertFalse(json.contains("20-30K"));
        assertFalse(json.contains("user_name"));
        assertTrue(json.contains("门槛封顶"));
    }

    @Test
    void matchContextExplainsNonEffectiveCapWarning() throws Exception {
        AssistantMatchRowEntity row = new AssistantMatchRowEntity();
        row.id = 10L;
        row.jobTitle = "后端开发";
        row.score = 15;
        row.rawScore = 15;
        row.capped = false;
        row.capScore = 75;
        row.capReason = "GATE_NEAR";
        row.coverageRatio = new BigDecimal("0.0000");
        row.gateScore = new BigDecimal("0.5000");
        row.evidenceCount = 8;
        row.engine = "RULE";
        row.reviewStatus = "PENDING";
        row.inputSnapshot = """
                {"gate_items":[{"type":"城市","judgement":"NEAR","note":"未填城市"}]}
                """;
        when(adminAssistantMapper.findMatchContext(10L)).thenReturn(row);

        AssistantContext context = service.build("MATCH", 10L);
        String json = objectMapper.writeValueAsString(context.data());

        assertTrue(json.contains("未实际封顶"));
        assertFalse(json.contains("最终分被门槛封顶"));
    }

    @Test
    void parseContextExcludesIdentityAndRequestIds() throws Exception {
        ParseTaskDetailVO task = new ParseTaskDetailVO("11", "58", "张三", "后端开发", "LLM",
                "FAILED", new BigDecimal("0.4200"), 1200, 300, new BigDecimal("0.0100"),
                "TIMEOUT", 2, OffsetDateTime.now(), "task-abc",
                "手机 13800138000 的岗位", "req-abc");
        when(adminParseService.detail(11L)).thenReturn(task);

        AssistantContext context = service.build("PARSE", 11L);
        String json = objectMapper.writeValueAsString(context.data());

        assertEquals("PARSE", context.type());
        assertTrue(json.contains("后端开发"));
        assertTrue(json.contains("TIMEOUT"));
        assertFalse(json.contains("13800138000"));
        assertFalse(json.contains("张三"));
        assertFalse(json.contains("user_name"));
        assertFalse(json.contains("request_id"));
        assertFalse(json.contains("task-abc"));
        assertFalse(json.contains("req-abc"));
    }

    @Test
    void overviewAggregatesWithoutUserData() {
        OverviewVO overview = new OverviewVO(
                new OverviewVO.Kpis(8, 2, new BigDecimal("0.7500"), new BigDecimal("1.20"),
                        new BigDecimal("3.40"), 1),
                List.of(new OverviewVO.Alert("warn", "解析成功率偏低", "失败 4 次", "/parses")),
                List.of(new OverviewVO.TrendPoint("2026-12-01", 10, new BigDecimal("0.8000"))),
                List.of(new OverviewVO.ErrorBucket("TIMEOUT", 4)),
                OffsetDateTime.now());
        when(adminOverviewService.overview(null, null)).thenReturn(overview);

        AssistantContext context = service.build("OVERVIEW", null);

        assertEquals("OVERVIEW", context.type());
        assertTrue(context.data().containsKey("kpis"));
        assertTrue(context.data().containsKey("alerts"));
        assertFalse(context.data().containsKey("users"));
    }

    @Test
    void contextTypeRequiresUnderlyingReadPermission() {
        AdminContext.set(1L, 1L, "ops@test.local", List.of("CUSTOM"),
                Set.of("assistant.use"));

        BizException ex = assertThrows(BizException.class,
                () -> service.build("OVERVIEW", null));

        assertEquals(ErrorCode.FORBIDDEN, ex.errorCode());
    }

    @Test
    void parseContextRequiresId() {
        BizException ex = assertThrows(BizException.class,
                () -> service.build("PARSE", null));

        assertEquals(ErrorCode.INVALID_PARAM, ex.errorCode());
    }
}
