package com.offerdesk.module.admin.settings.service.impl;

import com.offerdesk.module.admin.settings.service.AdminSettingsService;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.offerdesk.module.admin.settings.domain.dto.AdminSettingsPatch;
import com.offerdesk.module.admin.admins.domain.entity.AdminAccountRowEntity;
import com.offerdesk.module.admin.settings.mapper.AdminSettingsMapper;
import com.offerdesk.module.admin.auth.security.AdminContext;
import com.offerdesk.module.admin.settings.domain.vo.AdminBackupVO;
import com.offerdesk.module.admin.settings.domain.vo.AdminSettingsVO;
import com.offerdesk.module.admin.admins.domain.vo.AdminUserVO;
import com.offerdesk.module.admin.admins.domain.vo.AdminUserListVO;
import com.offerdesk.common.api.BizException;
import com.offerdesk.common.api.ErrorCode;
import com.offerdesk.common.security.SettingsSecretCipher;
import com.offerdesk.common.settings.domain.SystemSettingEntity;
import com.offerdesk.common.settings.mapper.SystemSettingsMapper;
import com.offerdesk.common.settings.service.SystemSettingsService;
import java.math.BigDecimal;
import java.net.URI;
import java.net.URISyntaxException;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.offerdesk.module.admin.audit.service.AdminAuditService;
import com.offerdesk.module.admin.settings.service.DatabaseBackupService;

/**
 * 管理端系统设置：读取、局部更新、危险操作与管理员列表。
 *
 * <p>四条约定：
 * <ol>
 *   <li>设置按节整段 JSON 保存（feature.flags / model.config / retention.policy），
 *       避免多字段并发更新互相覆盖；</li>
 *   <li>危险操作必须输入「确认执行」，且只能单向执行（关闭外部解析 / 暂停清理），
 *       恢复通过普通 PATCH 打开开关；</li>
 *   <li>每次修改都写审计（SETTINGS_UPDATE / SETTINGS_ACTION），只记节与字段名，
 *       不记完整 JSON；</li>
 *   <li>模型配置里没有密钥类字段，写审计是安全的。</li>
 * </ol>
 */
@Service
public class AdminSettingsServiceImpl implements AdminSettingsService {

    private static final String FEATURE_FLAGS_KEY = "feature.flags";
    private static final String MODEL_CONFIG_KEY = "model.config";
    private static final String RETENTION_POLICY_KEY = "retention.policy";

    private static final Set<String> ACTIONS = Set.of("DISABLE_EXTERNAL_PARSE", "PAUSE_PURGE_JOB");
    private static final Set<String> FALLBACKS = Set.of("RULE", "RETRY");
    private static final String CONFIRM_TEXT = "确认执行";
    private static final int MAX_MODEL_NAME_LENGTH = 128;
    private static final int MAX_BASE_URL_LENGTH = 512;
    private static final int MAX_API_KEY_LENGTH = 512;
    private static final long MAX_DAILY_BUDGET = 1_000_000L;
    private static final int MAX_TIMEOUT_SECONDS = 600;
    private static final int MAX_RETENTION_DAYS = 3650;

    private final SystemSettingsMapper systemSettingsMapper;
    private final AdminSettingsMapper adminSettingsMapper;
    private final AdminAuditService adminAuditService;
    private final ObjectMapper objectMapper;
    private final SystemSettingsService systemSettingsService;
    private final SettingsSecretCipher settingsSecretCipher;
    private final DatabaseBackupService databaseBackupService;

    public AdminSettingsServiceImpl(SystemSettingsMapper systemSettingsMapper,
            AdminSettingsMapper adminSettingsMapper, AdminAuditService adminAuditService,
            ObjectMapper objectMapper, SystemSettingsService systemSettingsService,
            SettingsSecretCipher settingsSecretCipher, DatabaseBackupService databaseBackupService) {
        this.systemSettingsMapper = systemSettingsMapper;
        this.adminSettingsMapper = adminSettingsMapper;
        this.adminAuditService = adminAuditService;
        this.objectMapper = objectMapper;
        this.systemSettingsService = systemSettingsService;
        this.settingsSecretCipher = settingsSecretCipher;
        this.databaseBackupService = databaseBackupService;
    }

    /** 读取设置：缺字段用默认值补全，updated_at 取最近一次修改时间。 */
    public AdminSettingsVO read() {
        Map<String, Map<String, Object>> sections = currentSections();
        OffsetDateTime latest = null;
        for (SystemSettingEntity row : systemSettingsMapper.findAll()) {
            if (row.updatedAt == null) {
                continue;
            }
            OffsetDateTime at = row.updatedAt.atOffset(ZoneOffset.UTC);
            if (latest == null || at.isAfter(latest)) {
                latest = at;
            }
        }
        return toVO(sections, latest);
    }

    /** 局部更新：只写提交了的节，字段为 null 的保持不变。 */
    @Transactional
    public AdminSettingsVO patch(AdminSettingsPatch patch, String ip) {
        AdminContext.requirePermission("settings.update");
        if (patch == null) {
            throw new BizException(ErrorCode.INVALID_PARAM, "请求体不能为空");
        }
        // 写前先锁行再读：整节覆盖保存时，两个管理员并发改同一节的不同字段会互相丢更新
        Map<String, Map<String, Object>> sections = lockedSections();
        List<String> changed = new ArrayList<>();

        if (patch.flags() != null) {
            applyFlags(sections.get(FEATURE_FLAGS_KEY), patch.flags(), changed);
        }
        if (patch.model() != null) {
            applyModel(sections.get(MODEL_CONFIG_KEY), patch.model(), changed);
        }
        if (patch.retention() != null) {
            applyRetention(sections.get(RETENTION_POLICY_KEY), patch.retention(), changed);
        }
        if (changed.isEmpty()) {
            // 没有实际变化：幂等返回当前设置，不写库也不记审计（前端保存未改动的表单不应报错）
            return read();
        }

        long adminId = AdminContext.requireAdminId();
        if (patch.flags() != null) {
            write(FEATURE_FLAGS_KEY, sections.get(FEATURE_FLAGS_KEY), adminId);
        }
        if (patch.model() != null) {
            write(MODEL_CONFIG_KEY, sections.get(MODEL_CONFIG_KEY), adminId);
        }
        if (patch.retention() != null) {
            write(RETENTION_POLICY_KEY, sections.get(RETENTION_POLICY_KEY), adminId);
        }
        adminAuditService.log(null, "SETTINGS_UPDATE", "SETTINGS", null, "SUCCESS",
                Map.of("keys", changed), ip);
        return read();
    }

    /** 危险操作：必须输入「确认执行」；只做关闭类动作，恢复用 PATCH。 */
    @Transactional
    public AdminSettingsVO action(String action, String confirmText, String ip) {
        AdminContext.requirePermission("settings.update");
        String normalized = action == null ? null : action.trim();
        if (normalized == null || !ACTIONS.contains(normalized)) {
            throw new BizException(ErrorCode.INVALID_PARAM, "action 非法");
        }
        if (confirmText == null || !CONFIRM_TEXT.equals(confirmText.trim())) {
            throw new BizException(ErrorCode.INVALID_PARAM, "危险操作需要输入「确认执行」");
        }
        // 与 PATCH 共用同一把行锁，避免危险操作把别人刚提交的开关覆盖回旧值
        Map<String, Map<String, Object>> sections = lockedSections();
        Map<String, Object> flags = sections.get(FEATURE_FLAGS_KEY);
        switch (normalized) {
            case "DISABLE_EXTERNAL_PARSE" -> flags.put("externalParse", false);
            case "PAUSE_PURGE_JOB" -> flags.put("purgeJob", false);
            default -> throw new BizException(ErrorCode.INVALID_PARAM, "action 非法");
        }
        write(FEATURE_FLAGS_KEY, flags, AdminContext.requireAdminId());
        adminAuditService.log(null, "SETTINGS_ACTION", "SETTINGS", null, "SUCCESS",
                Map.of("action", normalized), ip);
        return read();
    }

    /** 管理员与角色列表（只读，不含任何敏感列）。 */
    /** 数据库备份列表及当前保留天数。 */
    public AdminBackupVO backups() {
        AdminContext.requirePermission("settings.read");
        return new AdminBackupVO(systemSettingsService.backupRetentionDays(),
                databaseBackupService.list().stream()
                        .map(file -> new AdminBackupVO.BackupFile(file.fileName(), file.size(), file.createdAt()))
                        .toList());
    }

    /** 手动触发一次数据库备份，并写审计。 */
    public AdminBackupVO backupNow(String ip) {
        AdminContext.requirePermission("settings.update");
        DatabaseBackupService.BackupResult result = databaseBackupService.backupNow("MANUAL");
        adminAuditService.log(null, "DATABASE_BACKUP", "SYSTEM", null, "SUCCESS",
                Map.of("file", result.fileName(), "size", result.size()), ip);
        return backups();
    }

    public AdminUserListVO listAdmins() {
        List<AdminAccountRowEntity> rows = adminSettingsMapper.listAdmins();
        return new AdminUserListVO(rows.stream().map(AdminUserVO::of).toList());
    }

    // ------------------------------------------------------------------

    /**
     * 写前读取：先锁住全部设置行，再按节解析内容。
     * 拿锁之后再读，才是「前一个写入事务已提交」后的最新值，后面的整节覆盖才不会丢字段。
     */
    private Map<String, Map<String, Object>> lockedSections() {
        Map<String, String> values = new HashMap<>();
        for (SystemSettingEntity row : systemSettingsMapper.findAllForUpdate()) {
            values.put(row.settingKey, row.settingValue);
        }
        Map<String, Map<String, Object>> sections = new HashMap<>();
        sections.put(FEATURE_FLAGS_KEY, parse(values.get(FEATURE_FLAGS_KEY)));
        sections.put(MODEL_CONFIG_KEY, parse(values.get(MODEL_CONFIG_KEY)));
        sections.put(RETENTION_POLICY_KEY, parse(values.get(RETENTION_POLICY_KEY)));
        return sections;
    }

    private Map<String, Map<String, Object>> currentSections() {
        Map<String, Map<String, Object>> sections = new HashMap<>();
        sections.put(FEATURE_FLAGS_KEY, parse(systemSettingsMapper.findValue(FEATURE_FLAGS_KEY)));
        sections.put(MODEL_CONFIG_KEY, parse(systemSettingsMapper.findValue(MODEL_CONFIG_KEY)));
        sections.put(RETENTION_POLICY_KEY, parse(systemSettingsMapper.findValue(RETENTION_POLICY_KEY)));
        return sections;
    }

    private Map<String, Object> parse(String json) {
        if (json == null || json.isBlank()) {
            return new LinkedHashMap<>();
        }
        try {
            Map<String, Object> parsed = objectMapper.readValue(json, new TypeReference<Map<String, Object>>() {
            });
            return new LinkedHashMap<>(parsed);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("系统设置 JSON 损坏：" + ex.getOriginalMessage(), ex);
        }
    }

    private void write(String key, Map<String, Object> section, long adminId) {
        try {
            adminSettingsMapper.upsert(key, objectMapper.writeValueAsString(section), adminId);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("系统设置序列化失败：" + ex.getOriginalMessage(), ex);
        }
    }

    private void applyFlags(Map<String, Object> target, AdminSettingsPatch.Flags patch, List<String> changed) {
        applyFlag(target, "externalParse", patch.externalParse(), changed);
        applyFlag(target, "wechatPush", patch.wechatPush(), changed);
        applyFlag(target, "autoRetry", patch.autoRetry(), changed);
        applyFlag(target, "purgeJob", patch.purgeJob(), changed);
        applyFlag(target, "manualReview", patch.manualReview(), changed);
    }

    private void applyFlag(Map<String, Object> target, String key, Boolean value, List<String> changed) {
        if (value == null) {
            return;
        }
        if (!value.equals(target.get(key))) {
            changed.add(FEATURE_FLAGS_KEY + "." + key);
        }
        target.put(key, value);
    }

    private void applyModel(Map<String, Object> target, AdminSettingsPatch.Model patch, List<String> changed) {
        // 旧版本的 provider/region 只是展示字段，已从契约移除；保存时顺手清掉。
        target.remove("provider");
        target.remove("region");
        if (patch.enabled() != null) {
            if (!patch.enabled().equals(target.get("enabled"))) {
                changed.add(MODEL_CONFIG_KEY + ".enabled");
            }
            target.put("enabled", patch.enabled());
        }
        if (patch.modelName() != null) {
            applyOptionalText(target, "modelName", patch.modelName(), MAX_MODEL_NAME_LENGTH, changed);
        }
        if (patch.baseUrl() != null) {
            applyBaseUrl(target, patch.baseUrl(), changed);
        }
        applyApiKey(target, patch.apiKey(), patch.clearApiKey(), changed);
        if (patch.dailyBudgetCny() != null) {
            BigDecimal budget = patch.dailyBudgetCny();
            if (budget.signum() < 0 || budget.compareTo(BigDecimal.valueOf(MAX_DAILY_BUDGET)) > 0) {
                throw new BizException(ErrorCode.INVALID_PARAM, "daily_budget_cny 必须在 0 到 1000000 之间");
            }
            if (!equalsNumber(target.get("dailyBudgetCny"), budget)) {
                changed.add(MODEL_CONFIG_KEY + ".dailyBudgetCny");
            }
            target.put("dailyBudgetCny", budget);
        }
        if (patch.timeoutSeconds() != null) {
            int timeout = patch.timeoutSeconds();
            if (timeout < 1 || timeout > MAX_TIMEOUT_SECONDS) {
                throw new BizException(ErrorCode.INVALID_PARAM, "timeout_seconds 必须在 1 到 600 之间");
            }
            if (!Integer.valueOf(timeout).equals(asInteger(target.get("timeoutSeconds")))) {
                changed.add(MODEL_CONFIG_KEY + ".timeoutSeconds");
            }
            target.put("timeoutSeconds", timeout);
        }
        if (patch.fallback() != null) {
            String fallback = patch.fallback().trim().toUpperCase(java.util.Locale.ROOT);
            if (!FALLBACKS.contains(fallback)) {
                throw new BizException(ErrorCode.INVALID_PARAM, "fallback 只支持 RULE 或 RETRY");
            }
            if (!fallback.equals(target.get("fallback"))) {
                changed.add(MODEL_CONFIG_KEY + ".fallback");
            }
            target.put("fallback", fallback);
        }
    }

    /**
     * 可清空的文本覆盖项：null 表示本次不动，空字符串表示删除覆盖并回退到部署环境。
     */
    private void applyOptionalText(Map<String, Object> target, String key, String value, int maxLength,
            List<String> changed) {
        String text = value.trim();
        if (text.isEmpty()) {
            if (target.remove(key) != null) {
                changed.add(MODEL_CONFIG_KEY + "." + key + "Cleared");
            }
            return;
        }
        if (text.length() > maxLength) {
            throw new BizException(ErrorCode.INVALID_PARAM, key + " 不能超过 " + maxLength + " 个字符");
        }
        if (!text.equals(target.get(key))) {
            changed.add(MODEL_CONFIG_KEY + "." + key);
        }
        target.put(key, text);
    }

    /** 接口地址只接受 http/https，避免把后台请求指向 file: 等协议。 */
    private void applyBaseUrl(Map<String, Object> target, String value, List<String> changed) {
        String text = value.trim();
        if (text.isEmpty()) {
            if (target.remove("baseUrl") != null) {
                changed.add(MODEL_CONFIG_KEY + ".baseUrlCleared");
            }
            return;
        }
        if (text.length() > MAX_BASE_URL_LENGTH) {
            throw new BizException(ErrorCode.INVALID_PARAM, "base_url 不能超过 " + MAX_BASE_URL_LENGTH + " 个字符");
        }
        try {
            URI uri = new URI(text);
            String scheme = uri.getScheme();
            boolean http = "http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme);
            if (!http || uri.getHost() == null || uri.getHost().isBlank()) {
                throw new URISyntaxException(text, "必须是 http/https 地址");
            }
        } catch (URISyntaxException ex) {
            throw new BizException(ErrorCode.INVALID_PARAM, "base_url 必须是有效的 http 或 https 地址");
        }
        if (!text.equals(target.get("baseUrl"))) {
            changed.add(MODEL_CONFIG_KEY + ".baseUrl");
        }
        target.put("baseUrl", text);
    }

    /** 密钥只写不读：空值表示保持原密钥，clearApiKey=true 表示删除数据库覆盖。 */
    private void applyApiKey(Map<String, Object> target, String apiKey, Boolean clearApiKey, List<String> changed) {
        if (Boolean.TRUE.equals(clearApiKey)) {
            if (apiKey != null && !apiKey.isBlank()) {
                throw new BizException(ErrorCode.INVALID_PARAM, "clear_api_key 与 api_key 不能同时提交");
            }
            if (target.remove("apiKey") != null) {
                changed.add(MODEL_CONFIG_KEY + ".apiKeyCleared");
            }
            return;
        }
        if (apiKey == null) {
            return;
        }
        String key = apiKey.trim();
        if (key.isEmpty()) {
            return;
        }
        if (key.length() > MAX_API_KEY_LENGTH) {
            throw new BizException(ErrorCode.INVALID_PARAM, "api_key 不能超过 " + MAX_API_KEY_LENGTH + " 个字符");
        }
        Object stored = target.get("apiKey");
        String current = stored instanceof String text ? settingsSecretCipher.decrypt(text) : null;
        boolean alreadyEncrypted = stored instanceof String text && settingsSecretCipher.isEncrypted(text);
        if (!key.equals(current) || !alreadyEncrypted) {
            changed.add(MODEL_CONFIG_KEY + ".apiKey");
            target.put("apiKey", settingsSecretCipher.encrypt(key));
        }
    }

    private void applyRetention(Map<String, Object> target, AdminSettingsPatch.Retention patch,
            List<String> changed) {
        applyDays(target, "auditDays", patch.auditDays(), changed);
        applyDays(target, "analyzerDays", patch.analyzerDays(), changed);
        applyDays(target, "backupDays", patch.backupDays(), changed);
    }

    private void applyDays(Map<String, Object> target, String key, Integer value, List<String> changed) {
        if (value == null) {
            return;
        }
        if (value < 1 || value > MAX_RETENTION_DAYS) {
            throw new BizException(ErrorCode.INVALID_PARAM, key + " 必须在 1 到 3650 之间");
        }
        if (!Integer.valueOf(value).equals(asInteger(target.get(key)))) {
            changed.add(RETENTION_POLICY_KEY + "." + key);
        }
        target.put(key, value);
    }

    private static boolean equalsNumber(Object stored, BigDecimal value) {
        if (!(stored instanceof Number number)) {
            return false;
        }
        return BigDecimal.valueOf(number.doubleValue()).compareTo(value) == 0;
    }

    private static Integer asInteger(Object value) {
        return value instanceof Number number ? number.intValue() : null;
    }

    private static String storedText(Map<String, Object> source, String key) {
        Object value = source == null ? null : source.get(key);
        return value instanceof String text ? text : "";
    }

    private AdminSettingsVO toVO(Map<String, Map<String, Object>> sections, OffsetDateTime updatedAt) {
        Map<String, Object> modelSection = sections.get(MODEL_CONFIG_KEY);
        SystemSettingsService.ModelRuntime runtime = systemSettingsService.modelRuntime();
        boolean enabled = runtime.enabled();
        return new AdminSettingsVO(
                AdminSettingsVO.FeatureFlags.from(sections.get(FEATURE_FLAGS_KEY)),
                new AdminSettingsVO.ModelConfig(
                        runtime.enabled(),
                        storedText(modelSection, "modelName"),
                        storedText(modelSection, "baseUrl"),
                        runtime.dailyBudgetCny(),
                        runtime.timeoutSeconds(),
                        runtime.fallback()),
                new AdminSettingsVO.RuntimeInfo(
                        enabled,
                        enabled && runtime.callable(),
                        runtime.model(),
                        runtime.baseUrl(),
                        runtime.apiKeyConfigured(),
                        runtime.apiKeySource()),
                AdminSettingsVO.RetentionPolicy.from(sections.get(RETENTION_POLICY_KEY)),
                updatedAt);
    }
}