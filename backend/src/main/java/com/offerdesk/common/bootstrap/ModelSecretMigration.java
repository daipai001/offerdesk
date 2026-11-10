package com.offerdesk.common.bootstrap;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.offerdesk.common.security.SettingsSecretCipher;
import com.offerdesk.common.settings.mapper.SystemSettingsMapper;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * 启动时把历史明文模型密钥迁移为 AES-GCM 密文。
 *
 * <p>只处理 model.config 的 apiKey，且仅在未加密时原地更新一次；
 * JSON 损坏或更新失败只告警，不阻止应用启动。</p>
 */
@Component
public class ModelSecretMigration implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(ModelSecretMigration.class);
    private static final String MODEL_CONFIG_KEY = "model.config";

    private final SystemSettingsMapper systemSettingsMapper;
    private final ObjectMapper objectMapper;
    private final SettingsSecretCipher settingsSecretCipher;

    public ModelSecretMigration(SystemSettingsMapper systemSettingsMapper, ObjectMapper objectMapper,
            SettingsSecretCipher settingsSecretCipher) {
        this.systemSettingsMapper = systemSettingsMapper;
        this.objectMapper = objectMapper;
        this.settingsSecretCipher = settingsSecretCipher;
    }

    @Override
    public void run(ApplicationArguments args) {
        try {
            String json = systemSettingsMapper.findValue(MODEL_CONFIG_KEY);
            if (json == null || json.isBlank()) {
                return;
            }
            Map<String, Object> config = objectMapper.readValue(json,
                    new TypeReference<Map<String, Object>>() {
                    });
            Object stored = config.get("apiKey");
            if (!(stored instanceof String text) || text.isBlank()
                    || settingsSecretCipher.isEncrypted(text)) {
                return;
            }
            config.put("apiKey", settingsSecretCipher.encrypt(text));
            systemSettingsMapper.updateValue(MODEL_CONFIG_KEY, objectMapper.writeValueAsString(config));
            log.info("encrypted legacy model api key in system settings");
        } catch (Exception ex) {
            log.warn("migrate legacy model api key failed: {}", ex.getMessage());
        }
    }
}
