package com.offerdesk.user.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.offerdesk.user.mapper.SystemSettingsMapper;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * 系统设置的运行时读取：只暴露会影响业务行为的开关。
 *
 * <p>管理端写 system_settings，这里负责让开关真正生效：
 * <ul>
 *   <li>externalParse=false：所有解析强制走规则引擎；</li>
 *   <li>purgeJob=false：暂停注销清理调度；</li>
 *   <li>wechatPush=false：停止发送微信订阅消息（站内待办照常生成）；</li>
 *   <li>autoRetry=false：解析失败不再自动重试，只保留管理端手动重试；</li>
 *   <li>manualReview=false：新匹配报告自动放行，不进入待复核队列。</li>
 * </ul>
 * 另外对外提供保留策略的读取：审计日志与解析日志的保留天数由清理任务消费。
 * 读取失败或 JSON 损坏按默认开启处理并告警 —— 不静默改变业务行为。
 */
@Service
public class SystemSettingsService {

    private static final Logger log = LoggerFactory.getLogger(SystemSettingsService.class);
    private static final String FEATURE_FLAGS_KEY = "feature.flags";
    private static final String RETENTION_POLICY_KEY = "retention.policy";
    private static final int DEFAULT_AUDIT_DAYS = 730;
    private static final int DEFAULT_ANALYZER_DAYS = 30;
    private static final int MIN_RETENTION_DAYS = 1;
    private static final int MAX_RETENTION_DAYS = 3650;

    private final SystemSettingsMapper systemSettingsMapper;
    private final ObjectMapper objectMapper;

    public SystemSettingsService(SystemSettingsMapper systemSettingsMapper, ObjectMapper objectMapper) {
        this.systemSettingsMapper = systemSettingsMapper;
        this.objectMapper = objectMapper;
    }

    /** 全局外部解析开关；关闭后解析一律走规则引擎。 */
    public boolean externalParseEnabled() {
        return flag("externalParse");
    }

    /** 注销清理调度开关；关闭后定时任务跳过执行。 */
    public boolean purgeJobEnabled() {
        return flag("purgeJob");
    }

    /** 微信订阅消息推送开关；关闭后调度跳过发送，站内待办不受影响。 */
    public boolean wechatPushEnabled() {
        return flag("wechatPush");
    }

    /** 解析失败自动重试开关；关闭后只保留管理端手动重试。 */
    public boolean autoRetryEnabled() {
        return flag("autoRetry");
    }

    /** 匹配报告人工复核开关；关闭后新报告直接标记 REVIEWED，不再进入待复核队列。 */
    public boolean manualReviewEnabled() {
        return flag("manualReview");
    }

    /** 审计日志保留天数；缺省与设置页默认值一致（730 天）。 */
    public int auditRetentionDays() {
        return retentionDays("auditDays", DEFAULT_AUDIT_DAYS);
    }

    /** 解析日志保留天数；缺省与设置页默认值一致（30 天）。 */
    public int analyzerRetentionDays() {
        return retentionDays("analyzerDays", DEFAULT_ANALYZER_DAYS);
    }

    private int retentionDays(String name, int fallback) {
        String json = systemSettingsMapper.findValue(RETENTION_POLICY_KEY);
        if (json == null || json.isBlank()) {
            return fallback;
        }
        try {
            Map<String, Object> policy = objectMapper.readValue(json,
                    new TypeReference<Map<String, Object>>() {
                    });
            Object value = policy.get(name);
            if (!(value instanceof Number number)) {
                return fallback;
            }
            int days = number.intValue();
            // 越界值按默认处理：清理任务不因为一条脏配置删掉全部历史
            return days >= MIN_RETENTION_DAYS && days <= MAX_RETENTION_DAYS ? days : fallback;
        } catch (JsonProcessingException ex) {
            log.warn("read retention policy failed: {}", ex.getMessage());
            return fallback;
        }
    }

    private boolean flag(String name) {
        String json = systemSettingsMapper.findValue(FEATURE_FLAGS_KEY);
        if (json == null || json.isBlank()) {
            return true;
        }
        try {
            Map<String, Object> flags = objectMapper.readValue(json, new TypeReference<Map<String, Object>>() {
            });
            Object value = flags.get(name);
            return !(value instanceof Boolean flag) || flag;
        } catch (JsonProcessingException ex) {
            log.warn("read feature flags failed: {}", ex.getMessage());
            return true;
        }
    }
}